// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri

/**
 * Own client for Breezy Weather's official data-sharing ContentProvider.
 * Contract details and source references: docs/BREEZY_PROVIDER.md.
 */
class BreezySource(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
    private val variants: List<BreezyVariant> = BreezyContract.VARIANTS,
    private val json: kotlinx.serialization.json.Json = BreezyParser.defaultJson,
    private val cache: WeatherCache = FileWeatherCache.forContext(context.applicationContext),
    private val settings: WeatherSettings = SharedPrefsWeatherSettings(context.applicationContext),
) : WeatherDataSource {

    private val context: Context = context.applicationContext

    override val source: WeatherSource = WeatherSource.BREEZY

    override fun fetch(place: Place?): WeatherSnapshot {
        val installed = variants.filter { isInstalled(it.packageName) }
        if (installed.isEmpty()) {
            throw ProviderAbsentException("No Breezy Weather installation found")
        }

        val variant = installed.firstOrNull {
            context.checkSelfPermission(it.readPermission) == PackageManager.PERMISSION_GRANTED
        } ?: run {
            val first = installed.first()
            throw PermissionMissingException(first.readPermission, first.packageName)
        }

        try {
            val versionUri = Uri.parse(variant.contentUri(BreezyContract.PATH_VERSION))
            val major: Int
            val minor: Int
            val versionCursor = try {
                context.contentResolver.query(versionUri, null, null, null, null)
            } catch (e: IllegalArgumentException) {
                throw ProviderAbsentException(
                    "Breezy provider ${variant.authority} is not available: ${e.message}",
                )
            } catch (e: SecurityException) {
                throw PermissionMissingException(variant.readPermission, variant.packageName)
            }
            versionCursor ?: throw BreezyDataSharingDisabledException()
            versionCursor.use { cursor ->
                if (!cursor.moveToFirst()) {
                    throw EmptyDataException("Breezy provider version cursor is empty")
                }
                major = cursor.getIntOrThrow(BreezyContract.COLUMN_VERSION_MAJOR)
                minor = cursor.getIntOrThrow(BreezyContract.COLUMN_VERSION_MINOR)
            }
            if (major != BreezyContract.SUPPORTED_MAJOR_VERSION) {
                throw BreezyIncompatibleException(major, minor)
            }

            val location = queryPrimaryLocation(variant)
            return queryWeather(variant, location)
        } catch (e: WeatherSourceException) {
            throw e
        } catch (e: SecurityException) {
            throw PermissionMissingException(variant.readPermission, variant.packageName)
        } catch (e: Exception) {
            throw EmptyDataException("Failed to read Breezy Weather data: ${e.message}", e)
        }
    }

    private fun queryPrimaryLocation(variant: BreezyVariant): BreezyLocationRow {
        val uri = Uri.parse(variant.contentUri(BreezyContract.PATH_LOCATIONS))
            .buildUpon()
            .appendQueryParameter("limit", BreezyContract.LOCATIONS_LIMIT.toString())
            .build()
        val cursor = try {
            context.contentResolver.query(uri, null, null, null, null)
        } catch (e: RuntimeException) {
            if (e is SecurityException) throw e
            throw ProviderAbsentException("Could not query Breezy locations: ${e.message}")
        } ?: throw BreezyDataSharingDisabledException()

        val rows = cursor.use { c ->
            val idIdx = c.getColumnIndexOrThrow(BreezyContract.COLUMN_ID)
            val latIdx = c.getColumnIndexOrThrow(BreezyContract.COLUMN_LATITUDE)
            val lonIdx = c.getColumnIndexOrThrow(BreezyContract.COLUMN_LONGITUDE)
            val currentIdx = c.getColumnIndexOrThrow(BreezyContract.COLUMN_IS_CURRENT_POSITION)
            val tzIdx = c.getColumnIndexOrThrow(BreezyContract.COLUMN_TIMEZONE)
            val result = mutableListOf<BreezyLocationRow>()
            while (c.moveToNext()) {
                result += BreezyLocationRow(
                    id = c.getStringOrNull(idIdx) ?: continue,
                    lat = c.getDouble(latIdx),
                    lon = c.getDouble(lonIdx),
                    isCurrentPosition = c.getInt(currentIdx) > 0,
                    timeZone = c.getStringOrNull(tzIdx) ?: "UTC",
                    names = BreezyPlaceNames(
                        customName = c.getStringOrNull(BreezyContract.COLUMN_CUSTOM_NAME),
                        city = c.getStringOrNull(BreezyContract.COLUMN_CITY),
                        district = c.getStringOrNull(BreezyContract.COLUMN_DISTRICT),
                        admin4 = c.getStringOrNull(BreezyContract.COLUMN_ADMIN4),
                        admin3 = c.getStringOrNull(BreezyContract.COLUMN_ADMIN3),
                        admin2 = c.getStringOrNull(BreezyContract.COLUMN_ADMIN2),
                        admin1 = c.getStringOrNull(BreezyContract.COLUMN_ADMIN1),
                        country = c.getStringOrNull(BreezyContract.COLUMN_COUNTRY),
                    ),
                )
            }
            result
        }
        if (rows.isEmpty()) {
            throw EmptyDataException("Breezy Weather has no locations")
        }
        return rows.firstOrNull { it.isCurrentPosition } ?: rows.first()
    }

    private fun queryWeather(
        variant: BreezyVariant,
        location: BreezyLocationRow,
    ): WeatherSnapshot {
        val uri = Uri.parse(variant.contentUri(BreezyContract.PATH_WEATHER))
            .buildUpon()
            .appendQueryParameter("withDaily", "true")
            .appendQueryParameter("withHourly", "true")
            .appendQueryParameter("withMinutely", "false")
            .appendQueryParameter("withAlerts", "false")
            .appendQueryParameter("withNormals", "false")
            .appendQueryParameter("temperatureUnit", "c")
            .appendQueryParameter("speedUnit", "kph")
            .appendQueryParameter("precipitationUnit", "mm")
            .appendQueryParameter("pressureUnit", "hpa")
            .build()
        val cursor = try {
            context.contentResolver.query(
                uri,
                null,
                "id=${location.id}",
                null,
                null,
            )
        } catch (e: SecurityException) {
            throw e
        } catch (e: RuntimeException) {
            throw ProviderAbsentException("Could not query Breezy weather: ${e.message}")
        } ?: throw BreezyDataSharingDisabledException()

        val blobBytes = cursor.use { c ->
            if (!c.moveToFirst()) {
                throw EmptyDataException("Breezy returned no weather row for location")
            }
            val weatherIdx = c.getColumnIndexOrThrow(BreezyContract.COLUMN_WEATHER)
            if (c.isNull(weatherIdx)) {
                throw EmptyDataException("Breezy returned no weather data for location")
            }
            c.getBlob(weatherIdx)
        }
        val uncompressed = try {
            Gzip.decompress(blobBytes)
        } catch (e: Exception) {
            throw ParseException("Could not decompress Breezy weather blob: ${e.message}", e)
        }

        val place = PlaceResolver.resolve(
            lat = location.lat,
            lon = location.lon,
            names = location.names,
            cachedPlace = cache.read()?.place,
            configuredPlace = settings.manualPlace(),
        )
        return BreezyParser.parse(
            jsonText = uncompressed,
            place = place,
            timeZoneId = location.timeZone,
            nowMillis = clock(),
            json = json,
        )
    }

    private fun isInstalled(packageName: String): Boolean {
        return try {
            val info = context.packageManager.getPackageInfo(packageName, 0)
            info.applicationInfo?.enabled == true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun Cursor.getIntOrThrow(column: String): Int {
        val idx = getColumnIndexOrThrow(column)
        return if (isNull(idx)) 0 else getInt(idx)
    }

    private fun Cursor.getStringOrNull(index: Int): String? {
        return if (isNull(index)) null else getString(index)
    }

    private fun Cursor.getStringOrNull(column: String): String? {
        val index = getColumnIndex(column)
        return if (index < 0) null else getStringOrNull(index)
    }

    private data class BreezyLocationRow(
        val id: String,
        val lat: Double,
        val lon: Double,
        val isCurrentPosition: Boolean,
        val timeZone: String,
        val names: BreezyPlaceNames,
    )
}
