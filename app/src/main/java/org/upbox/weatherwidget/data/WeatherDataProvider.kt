// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import org.upbox.weatherwidget.WeatherIcons
import java.io.File
import java.io.FileNotFoundException

/**
 * Read-only ContentProvider contract v1; optional interface for third-party apps.
 *
 * Authority: org.upbox.weatherwidget.data, exported, guarded by the dangerous
 * read permission org.upbox.weatherwidget.permission.READ_WEATHER.
 * See docs/PROVIDER.md for the full contract.
 */
class WeatherDataProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        enforceReadPermission()
        if (uri.pathSegments != listOf(WeatherDataContract.PATH_V1, WeatherDataContract.PATH_SNAPSHOT)) {
            throw IllegalArgumentException("Unsupported URI: $uri")
        }
        val ctx = appContextOrThrow()
        val cursor = MatrixCursor(arrayOf(WeatherDataContract.COLUMN_JSON))
        val snapshot = FileWeatherCache.forContext(ctx).read()
            ?.let(PlaceResolver::sanitizeSnapshot)
        if (snapshot != null) {
            val settings = SharedPrefsWeatherSettings(ctx)
            val font = FontCatalog.load(ctx).resolve(settings.fontId)
            val payload = WeatherDataJson.encode(
                snapshot,
                settings.temperatureUnit,
                System.currentTimeMillis(),
                font,
            )
            cursor.addRow(arrayOf(payload))
        }
        cursor.setNotificationUri(ctx.contentResolver, WeatherDataContract.SNAPSHOT_URI)
        return cursor
    }

    override fun getType(uri: Uri): String? {
        enforceReadPermission()
        val segments = uri.pathSegments
        return when {
            segments == listOf(WeatherDataContract.PATH_V1, WeatherDataContract.PATH_SNAPSHOT) ->
                "application/json"
            segments == listOf(WeatherDataContract.PATH_V1, WeatherDataContract.PATH_FONT) ->
                "font/ttf"
            segments.size == 4 &&
                segments[0] == WeatherDataContract.PATH_V1 &&
                segments[1] == WeatherDataContract.PATH_ICON ->
                "image/png"
            else -> null
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        enforceReadPermission()
        if (mode != "r") {
            throw FileNotFoundException("Read-only provider; unsupported mode: $mode")
        }
        val ctx = appContextOrThrow()
        val segments = uri.pathSegments
        return when {
            segments == listOf(WeatherDataContract.PATH_V1, WeatherDataContract.PATH_FONT) -> {
                val font = FontCatalog.load(ctx).resolve(
                    SharedPrefsWeatherSettings(ctx).fontId,
                )
                openAsset(
                    ctx,
                    font.file,
                    "font-${font.id}.ttf",
                    "Font not found in the fixed list: ${font.file}",
                )
            }
            segments.size == 4 &&
                segments[0] == WeatherDataContract.PATH_V1 &&
                segments[1] == WeatherDataContract.PATH_ICON -> {
                val relativePath = when {
                    segments[2] == WeatherDataContract.PATH_METRIC -> {
                        val name = segments[3]
                        if (name !in WeatherDataContract.METRIC_NAMES) {
                            throw FileNotFoundException("Unknown metric icon: $name")
                        }
                        IconPackFormat.metricFile(name)
                    }
                    else -> {
                        val condition = Condition.entries.firstOrNull { it.name == segments[2] }
                            ?: throw FileNotFoundException("Unknown condition: ${segments[2]}")
                        val variant = segments[3]
                        when (variant) {
                            WeatherDataContract.VARIANT_DAY -> WeatherIcons.dailyFile(condition)
                            WeatherDataContract.VARIANT_NIGHT ->
                                WeatherIcons.currentFile(condition, isDay = false)
                            else -> throw FileNotFoundException("Unknown icon variant: $variant")
                        }
                    }
                }
                openPackEntry(ctx, relativePath)
            }
            else -> throw FileNotFoundException("Unsupported URI: $uri")
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        throw UnsupportedOperationException("Read-only provider")
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        throw UnsupportedOperationException("Read-only provider")
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int {
        throw UnsupportedOperationException("Read-only provider")
    }

    private fun enforceReadPermission() {
        val ctx = appContextOrThrow()
        if (ctx.checkCallingOrSelfPermission(WeatherDataContract.PERMISSION_READ_WEATHER) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            throw SecurityException(
                "Missing required permission ${WeatherDataContract.PERMISSION_READ_WEATHER}",
            )
        }
    }

    private fun appContextOrThrow(): Context {
        return requireNotNull(context) { "Provider is not attached" }.applicationContext
    }

    private fun openAsset(
        ctx: Context,
        assetPath: String,
        fileName: String,
        missingMessage: String,
    ): ParcelFileDescriptor {
        val dir = File(ctx.cacheDir, "provider-assets")
        synchronized(ASSET_LOCK) {
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, fileName)
            val tmp = File.createTempFile("extract-", ".tmp", dir)
            try {
                val input = try {
                    ctx.assets.open(assetPath)
                } catch (e: java.io.IOException) {
                    throw FileNotFoundException("$missingMessage ($assetPath)")
                }
                input.use { stream ->
                    tmp.outputStream().use { output ->
                        stream.copyTo(output)
                    }
                }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            } finally {
                if (tmp.exists()) tmp.delete()
            }
            return ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY)
        }
    }

    private fun openPackEntry(ctx: Context, relativePath: String): ParcelFileDescriptor {
        val bytes = IconPackStore(ctx).readActiveFile(relativePath)
            ?: throw FileNotFoundException("Icon not found in active pack: $relativePath")
        val dir = File(ctx.cacheDir, "provider-assets")
        synchronized(ASSET_LOCK) {
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, relativePath.replace('/', '_'))
            val tmp = File.createTempFile("extract-", ".tmp", dir)
            try {
                tmp.outputStream().use { it.write(bytes) }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            } finally {
                if (tmp.exists()) tmp.delete()
            }
            return ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY)
        }
    }

    companion object {
        private val ASSET_LOCK = Any()

        /** Notifies clients watching v1 (and descendants) after a refresh or settings change. */
        @Suppress("DEPRECATION")
        fun notifyChanged(context: Context) {
            val resolver = context.applicationContext.contentResolver
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                resolver.notifyChange(WeatherDataContract.BASE_URI, null, 0)
            } else {
                resolver.notifyChange(WeatherDataContract.BASE_URI, null, false)
            }
        }
    }
}
