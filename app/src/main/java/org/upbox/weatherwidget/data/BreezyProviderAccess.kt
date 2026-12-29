// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri

/**
 * Shared read access to Breezy Weather's data-sharing ContentProvider.
 *
 * Both the weather snapshot source and the forecast-tap date resolver use
 * these queries so they always select the same location and request the same
 * payload shape.
 */
internal object BreezyProviderAccess {

    data class LocationRow(
        val id: String,
        val lat: Double,
        val lon: Double,
        val isCurrentPosition: Boolean,
        val timeZone: String,
        val names: BreezyPlaceNames,
    ) {
        val isLocated: Boolean get() = PlaceResolver.isLocated(lat, lon)
    }

    fun isInstalled(context: Context, packageName: String): Boolean {
        return try {
            val info = context.packageManager.getPackageInfo(packageName, 0)
            info.applicationInfo?.enabled == true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun installedVariants(context: Context, variants: List<BreezyVariant>): List<BreezyVariant> =
        variants.filter { isInstalled(context, it.packageName) }

    fun hasPermission(context: Context, variant: BreezyVariant): Boolean =
        context.checkCallingOrSelfPermission(variant.readPermission) ==
            PackageManager.PERMISSION_GRANTED

    /** Queries the provider version and requires major 0, matching the contract. */
    fun queryVersion(context: Context, variant: BreezyVariant): Pair<Int, Int> {
        val versionUri = Uri.parse(variant.contentUri(BreezyContract.PATH_VERSION))
        val cursor = try {
            context.contentResolver.query(versionUri, null, null, null, null)
        } catch (e: IllegalArgumentException) {
            throw ProviderAbsentException(
                "Breezy provider ${variant.authority} is not available (${e.javaClass.simpleName})",
                e,
            )
        } catch (e: SecurityException) {
            throw PermissionMissingException(variant.readPermission, variant.packageName)
        } ?: throw BreezyDataSharingDisabledException()
        return cursor.use { c ->
            if (!c.moveToFirst()) {
                throw EmptyDataException("Breezy provider version cursor is empty")
            }
            val major = c.getIntOrThrow(BreezyContract.COLUMN_VERSION_MAJOR)
            val minor = c.getIntOrThrow(BreezyContract.COLUMN_VERSION_MINOR)
            major to minor
        }
    }

    /** Reads the provider version and rejects a non-zero major version. */
    fun requireCompatibleVersion(context: Context, variant: BreezyVariant) {
        val (major, minor) = queryVersion(context, variant)
        if (major != BreezyContract.SUPPORTED_MAJOR_VERSION) {
            throw BreezyIncompatibleException(major, minor)
        }
    }

    /**
     * Queries locations?limit=5 and prefers the current-position row, else the first.
     * If Breezy has not located that one yet, this fails: the next place in the list
     * can be another town.
     */
    fun queryPrimaryLocation(context: Context, variant: BreezyVariant): LocationRow {
        val rows = queryRows(context, variant, BreezyContract.LOCATIONS_LIMIT)
        val primary = rows.firstOrNull { it.isCurrentPosition } ?: rows.first()
        if (!primary.isLocated) throw BreezyNotLocatedException()
        return primary
    }

    /** All places that Breezy has located, in its own order. */
    fun queryLocations(context: Context, variant: BreezyVariant): List<LocationRow> =
        queryRows(context, variant, limit = null).filter { it.isLocated }

    /** Breezy's list as it is, also with places that are not located yet; never empty. */
    private fun queryRows(
        context: Context,
        variant: BreezyVariant,
        limit: Int?,
    ): List<LocationRow> {
        val uri = Uri.parse(variant.contentUri(BreezyContract.PATH_LOCATIONS))
            .buildUpon()
            .apply { limit?.let { appendQueryParameter("limit", it.toString()) } }
            .build()
        val cursor = try {
            context.contentResolver.query(uri, null, null, null, null)
        } catch (e: RuntimeException) {
            if (e is SecurityException) throw e
            throw ProviderAbsentException("Could not query Breezy locations (${e.javaClass.simpleName})", e)
        } ?: throw BreezyDataSharingDisabledException()

        val rows = cursor.use { c ->
            val idIdx = c.getColumnIndexOrThrow(BreezyContract.COLUMN_ID)
            val latIdx = c.getColumnIndexOrThrow(BreezyContract.COLUMN_LATITUDE)
            val lonIdx = c.getColumnIndexOrThrow(BreezyContract.COLUMN_LONGITUDE)
            val currentIdx = c.getColumnIndexOrThrow(BreezyContract.COLUMN_IS_CURRENT_POSITION)
            val tzIdx = c.getColumnIndexOrThrow(BreezyContract.COLUMN_TIMEZONE)
            val result = mutableListOf<LocationRow>()
            while (c.moveToNext()) {
                result += LocationRow(
                    id = c.getStringOrNull(idIdx) ?: continue,
                    lat = c.getDoubleOrNaN(latIdx),
                    lon = c.getDoubleOrNaN(lonIdx),
                    isCurrentPosition = c.getInt(currentIdx) > 0,
                    timeZone = c.getStringOrNull(tzIdx).orEmpty(),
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
        return rows
    }

    /** Queries the weather row for [locationId] and returns the decompressed JSON. */
    fun queryWeatherJson(
        context: Context,
        variant: BreezyVariant,
        locationId: String,
    ): String {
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
                "id=$locationId",
                null,
                null,
            )
        } catch (e: SecurityException) {
            throw e
        } catch (e: RuntimeException) {
            throw ProviderAbsentException("Could not query Breezy weather (${e.javaClass.simpleName})", e)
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
        val json = try {
            Gzip.decompress(blobBytes)
        } catch (e: Exception) {
            throw ParseException("Could not parse the Breezy Weather data", e)
        }
        // Breezy encodes the weather it has never loaded like this.
        if (json.trim() == "null") throw BreezyNoWeatherException()
        return json
    }

    fun Cursor.getIntOrThrow(column: String): Int {
        val idx = getColumnIndexOrThrow(column)
        return if (isNull(idx)) 0 else getInt(idx)
    }

    /** getDouble would turn a missing coordinate into 0, a place on the equator. */
    private fun Cursor.getDoubleOrNaN(index: Int): Double =
        if (isNull(index)) Double.NaN else getDouble(index)

    fun Cursor.getStringOrNull(index: Int): String? {
        return if (isNull(index)) null else getString(index)
    }

    fun Cursor.getStringOrNull(column: String): String? {
        val index = getColumnIndex(column)
        return if (index < 0) null else getStringOrNull(index)
    }
}
