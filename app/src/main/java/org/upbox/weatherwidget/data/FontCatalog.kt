// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException

/**
 * One checked pixel font from the fixed list in assets/fonts.json.
 *
 * `file` and `licenseFile` are paths relative to the app assets directory.
 * Only fonts that passed scripts/check_font_grid.py and
 * scripts/check_font_render.py are listed there; users cannot add fonts yet.
 */
@Serializable
data class FontEntry(
    val id: String,
    val name: String,
    val license: String,
    val gridUnit: Int,
    val upm: Int,
    val nativePx: Int,
    val monospace: Boolean,
    val file: String,
    val licenseFile: String,
    /** Letters this font cannot draw normally, mapped to letters it can draw. */
    val fallbacks: Map<String, String> = emptyMap(),
)

@Serializable
private data class FontCatalogJson(
    val default: String,
    val fonts: List<FontEntry>,
)

/** The fixed, checked font list packaged in assets/fonts.json. */
class FontCatalog private constructor(
    val defaultId: String,
    val fonts: List<FontEntry>,
) {
    fun resolve(id: String?): FontEntry {
        return fonts.firstOrNull { it.id == id }
            ?: fonts.firstOrNull { it.id == defaultId }
            ?: error("fonts.json has no default font '$defaultId'")
    }

    companion object {
        const val ASSET_NAME = "fonts.json"
        const val DEFAULT_FONT_ID = "press-start-2p"
        private val json = Json { ignoreUnknownKeys = true }

        fun load(context: Context): FontCatalog {
            val text = try {
                context.applicationContext.assets.open(ASSET_NAME)
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
            } catch (e: IOException) {
                throw IllegalStateException("Cannot read assets/$ASSET_NAME", e)
            }
            val parsed = json.decodeFromString<FontCatalogJson>(text)
            require(parsed.fonts.isNotEmpty()) { "fonts.json has no fonts" }
            require(parsed.fonts.map { it.id }.distinct().size == parsed.fonts.size) {
                "fonts.json has duplicate font ids"
            }
            require(parsed.fonts.any { it.id == parsed.default }) {
                "fonts.json default '${parsed.default}' is not in the font list"
            }
            parsed.fonts.forEach { font ->
                require(font.id.isNotBlank() && font.name.isNotBlank()) {
                    "fonts.json entries need a non-empty id and name"
                }
                require(font.file.startsWith("fonts/") && font.licenseFile.startsWith("fonts/")) {
                    "font files must be under assets/fonts/: ${font.id}"
                }
                font.fallbacks.forEach { (from, to) ->
                    require(from.codePointCount(0, from.length) == 1 && from.isNotEmpty()) {
                        "font fallback keys must be one character: ${font.id}"
                    }
                    require(to.isNotEmpty()) {
                        "font fallback targets must not be empty: ${font.id}"
                    }
                }
            }
            return FontCatalog(parsed.default, parsed.fonts)
        }
    }
}
