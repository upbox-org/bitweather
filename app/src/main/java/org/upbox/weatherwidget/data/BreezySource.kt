// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context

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
        val installed = BreezyProviderAccess.installedVariants(context, variants)
        if (installed.isEmpty()) {
            throw ProviderAbsentException("No Breezy Weather installation found")
        }

        val variant = installed.firstOrNull {
            BreezyProviderAccess.hasPermission(context, it)
        } ?: run {
            val first = installed.first()
            throw PermissionMissingException(first.readPermission, first.packageName)
        }

        var knownPlace: Place? = null
        fun failed(e: WeatherSourceException) = e.also { it.place = knownPlace }
        try {
            BreezyProviderAccess.requireCompatibleVersion(context, variant)
            val location = BreezyProviderAccess.queryPrimaryLocation(context, variant)
            val place = PlaceResolver.resolve(
                lat = location.lat,
                lon = location.lon,
                names = location.names,
                cachedPlace = cache.read()?.place,
                configuredPlace = settings.manualPlace(),
            )
            knownPlace = place
            val uncompressed = BreezyProviderAccess.queryWeatherJson(
                context,
                variant,
                location.id,
            )
            return BreezyParser.parse(
                jsonText = uncompressed,
                place = place,
                timeZoneId = location.timeZone,
                nowMillis = clock(),
                json = json,
                locationId = location.id,
            )
        } catch (e: WeatherSourceException) {
            throw failed(e)
        } catch (e: SecurityException) {
            throw failed(PermissionMissingException(variant.readPermission, variant.packageName))
        } catch (e: Exception) {
            throw failed(EmptyDataException("Failed to read Breezy Weather data (${e.javaClass.simpleName})", e))
        }
    }
}
