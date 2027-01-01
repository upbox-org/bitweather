// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context

data class LicenceDocument(
    val title: String?,
    val shownText: String,
    val assetPath: String,
)

data class LicenceEntry(
    val key: String,
    val title: String,
    val documents: List<LicenceDocument>,
)

/** Loads licence files from assets and joins hard-wrapped prose lines for phones. */
object LicenceText {

    fun load(context: Context): List<LicenceEntry> {
        fun document(path: String, titleRes: Int? = null): LicenceDocument? {
            val raw = runCatching {
                context.applicationContext.assets.open(path)
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
            }.getOrNull() ?: return null
            return LicenceDocument(
                title = titleRes?.let { context.getString(it) },
                shownText = reflow(raw),
                assetPath = path,
            )
        }

        fun entry(key: String, titleRes: Int, documents: List<LicenceDocument?>): LicenceEntry? {
            val present = documents.filterNotNull()
            if (present.isEmpty()) return null
            return LicenceEntry(key, context.getString(titleRes), present)
        }

        return listOfNotNull(
            entry(
                key = "app",
                titleRes = R.string.licences_item_app,
                documents = listOf(
                    document("licenses/GPL-3.0-or-later.txt"),
                ),
            ),
            entry(
                key = "press-start-2p",
                titleRes = R.string.licences_item_press_start,
                documents = listOf(
                    document("fonts/PressStart2P-OFL.txt"),
                ),
            ),
            entry(
                key = "micro5",
                titleRes = R.string.licences_item_micro5,
                documents = listOf(
                    document("fonts/Micro5-OFL.txt"),
                ),
            ),
            entry(
                key = "jersey15",
                titleRes = R.string.licences_item_jersey15,
                documents = listOf(
                    document("fonts/Jersey15-OFL.txt"),
                ),
            ),
            entry(
                key = "pixeloid-sans",
                titleRes = R.string.licences_item_pixeloid_sans,
                documents = listOf(
                    document("fonts/PixeloidSans-OFL.txt"),
                ),
            ),
            entry(
                key = "proggyclean",
                titleRes = R.string.licences_item_proggyclean,
                documents = listOf(
                    document("fonts/ProggyClean-MIT.txt"),
                ),
            ),
            entry(
                key = "monocraft",
                titleRes = R.string.licences_item_monocraft,
                documents = listOf(
                    document("fonts/Monocraft-OFL.txt"),
                ),
            ),
            entry(
                key = "scientifica",
                titleRes = R.string.licences_item_scientifica,
                documents = listOf(
                    document("fonts/Scientifica-OFL.txt"),
                ),
            ),
            entry(
                key = "tiny5",
                titleRes = R.string.licences_item_tiny5,
                documents = listOf(
                    document("fonts/Tiny5-OFL.txt"),
                ),
            ),
            entry(
                key = "ark-pixel-10",
                titleRes = R.string.licences_item_ark_pixel_10,
                documents = listOf(
                    document("fonts/ArkPixel10-OFL.txt"),
                ),
            ),
            entry(
                key = "weather-icons",
                titleRes = R.string.licences_item_weather_icons,
                documents = listOf(
                    document("licenses/THIRD-PARTY-NOTICES.txt", R.string.licences_doc_third_party),
                ),
            ),
            entry(
                key = "syed-icons",
                titleRes = R.string.licences_item_syed,
                documents = listOf(
                    document("licenses/THIRD-PARTY-NOTICES.txt", R.string.licences_doc_third_party),
                ),
            ),
            entry(
                key = "libraries",
                titleRes = R.string.licences_item_libraries,
                documents = listOf(
                    document("licenses/THIRD-PARTY-NOTICES.txt", R.string.licences_doc_third_party),
                    document("licenses/Apache-2.0.txt", R.string.licences_doc_apache),
                ),
            ),
        )
    }

    /**
     * Joins wrapped paragraph lines and list continuations with a single space.
     * Empty lines, headings, rules and list starts stay as their own lines.
     */
    fun reflow(raw: String): String {
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = ArrayList<String>()
        var lastKind = Kind.NONE

        fun continuation(text: String) {
            if (out.isNotEmpty() && (lastKind == Kind.PARAGRAPH || lastKind == Kind.LIST_ITEM)) {
                val last = out[out.size - 1]
                out[out.size - 1] = if (last.isEmpty()) text else "$last $text"
            } else {
                out.add(text)
                lastKind = Kind.PARAGRAPH
            }
        }

        for (line in lines) {
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> {
                    out.add("")
                    lastKind = Kind.NONE
                }
                isRule(trimmed) -> {
                    out.add(trimmed)
                    lastKind = Kind.HEADING
                }
                isHeading(trimmed) -> {
                    out.add(trimmed)
                    lastKind = Kind.HEADING
                }
                isListItem(trimmed) -> {
                    out.add(trimmed)
                    lastKind = Kind.LIST_ITEM
                }
                else -> continuation(trimmed)
            }
        }
        var result = out.joinToString("\n")
        while (result.startsWith("\n")) result = result.substring(1)
        while (result.endsWith("\n")) result = result.dropLast(1)
        return result
    }

    private enum class Kind { NONE, PARAGRAPH, LIST_ITEM, HEADING }

    private fun isRule(trimmed: String): Boolean {
        if (trimmed.length < 3) return false
        return trimmed.all { it == '-' || it == '=' || it == '_' || it == '*' }
    }

    private fun isHeading(trimmed: String): Boolean {
        if (trimmed.length > 90) return false
        val letters = trimmed.filter { it.isLetter() }
        if (letters.length >= 2 && letters.all { it.isUpperCase() }) return true
        if (NUMBERED_HEADING.matches(trimmed)) return true
        if (trimmed.startsWith("APPENDIX:")) return true
        return false
    }

    private fun isListItem(trimmed: String): Boolean = LIST_ITEM.containsMatchIn(trimmed)

    private val NUMBERED_HEADING = Regex("""^\d+\.\s+[A-Z][A-Za-z ]+\.$""")
    private val LIST_ITEM = Regex("""^(?:[-*•]|\(?[a-zA-Z0-9]{1,3}[.)])\s+""")
}
