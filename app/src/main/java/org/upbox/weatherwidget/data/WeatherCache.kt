// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

interface WeatherCache {
    fun read(): WeatherSnapshot?
    fun write(snapshot: WeatherSnapshot)
}

class FileWeatherCache(
    private val file: File,
    private val json: Json = defaultJson(),
) : WeatherCache {

    override fun read(): WeatherSnapshot? {
        return try {
            if (!file.exists()) return null
            val snapshot = json.decodeFromString<WeatherSnapshot>(file.readText(Charsets.UTF_8))
            PlaceResolver.sanitizeSnapshot(snapshot)
        } catch (_: Exception) {
            null
        }
    }

    override fun write(snapshot: WeatherSnapshot) {
        val parent = file.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val text = json.encodeToString(snapshot)
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(text, Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        const val FILE_NAME = "weather_cache.json"

        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun forContext(context: Context): FileWeatherCache {
            return FileWeatherCache(File(context.applicationContext.filesDir, FILE_NAME))
        }
    }
}

object Staleness {
    const val STALE_AFTER_MILLIS: Long = 3L * 60L * 60L * 1000L

    fun isStale(updatedAt: Long, nowMillis: Long): Boolean {
        return nowMillis - updatedAt > STALE_AFTER_MILLIS
    }

    fun isStale(snapshot: WeatherSnapshot, nowMillis: Long): Boolean {
        return isStale(snapshot.updatedAt, nowMillis)
    }
}
