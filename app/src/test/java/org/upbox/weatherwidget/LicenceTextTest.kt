// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.Context
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LicenceTextTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun words(text: String): List<String> =
        Regex("""\S+""").findAll(text).map { it.value }.toList()

    private fun assetText(path: String): String =
        context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test
    fun `reflow keeps every word of every licence file`() {
        val paths = (context.assets.list("licenses").orEmpty().toList() +
            context.assets.list("fonts").orEmpty().toList())
            .filter { it.endsWith(".txt") }
        assertTrue("no licence assets found", paths.isNotEmpty())
        for (name in context.assets.list("licenses").orEmpty()) {
            if (!name.endsWith(".txt")) continue
            val raw = assetText("licenses/$name")
            val shown = LicenceText.reflow(raw)
            assertEquals("words lost in licenses/$name", words(raw), words(shown))
            assertTrue("licenses/$name was not reflowed", shown.lines().size <= raw.lines().size)
        }
        for (name in context.assets.list("fonts").orEmpty()) {
            if (!name.endsWith(".txt")) continue
            val raw = assetText("fonts/$name")
            val shown = LicenceText.reflow(raw)
            assertEquals("words lost in fonts/$name", words(raw), words(shown))
        }
        val gpl = LicenceText.reflow(assetText("licenses/GPL-3.0-or-later.txt"))
        assertTrue(gpl.contains("GNU GENERAL PUBLIC LICENSE"))
        assertTrue(gpl.contains("\n\n"))
        val notices = LicenceText.reflow(assetText("licenses/THIRD-PARTY-NOTICES.txt"))
        assertTrue(notices.lines().any { it.startsWith("- Kotlin standard library") })
        assertTrue(notices.lines().any { it.startsWith("  ") || it.startsWith("- ") })
    }

    @Test
    fun `catalogue lists app fonts and libraries with their own texts`() {
        val entries = LicenceText.load(context)
        assertEquals(
            listOf(
                "app", "press-start-2p", "micro5", "jersey15", "pixeloid-sans",
                "proggyclean", "monocraft", "scientifica", "tiny5", "ark-pixel-10",
                "weather-icons", "syed-icons", "libraries",
            ),
            entries.map { it.key },
        )
        assertEquals(
            "Weather icons based on art by Riclmbr (CC0 1.0)",
            entries.first { it.key == "weather-icons" }.title,
        )
        assertEquals(
            "Pixel icons by Syed Sarib (CC BY 4.0), modified",
            entries.first { it.key == "syed-icons" }.title,
        )
        val paths = entries.flatMap { entry -> entry.documents.map { it.assetPath } }.toSet()
        assertEquals(
            setOf(
                "licenses/GPL-3.0-or-later.txt",
                "fonts/PressStart2P-OFL.txt",
                "fonts/Micro5-OFL.txt",
                "fonts/Jersey15-OFL.txt",
                "fonts/PixeloidSans-OFL.txt",
                "fonts/ProggyClean-MIT.txt",
                "fonts/Monocraft-OFL.txt",
                "fonts/Scientifica-OFL.txt",
                "fonts/Tiny5-OFL.txt",
                "fonts/ArkPixel10-OFL.txt",
                "licenses/THIRD-PARTY-NOTICES.txt",
                "licenses/Apache-2.0.txt",
            ),
            paths,
        )
        for (entry in entries) {
            for (document in entry.documents) {
                assertEquals(
                    "words lost in ${document.assetPath}",
                    words(assetText(document.assetPath)),
                    words(document.shownText),
                )
            }
        }
        val libraries = entries.first { it.key == "libraries" }
        assertEquals(2, libraries.documents.size)
        assertEquals(listOf("Third-party notices", "Apache License 2.0"), libraries.documents.map { it.title })
    }

    @Test
    fun `licence list starts closed and each line toggles its text`() {
        val controller = Robolectric.buildActivity(LicencesActivity::class.java).setup()
        val activity = controller.get()
        val sections = activity.findViewById<LinearLayout>(R.id.licences_sections)
        assertEquals(26, sections.childCount)
        val density = context.resources.displayMetrics.density
        for (index in 0 until sections.childCount step 2) {
            val row = sections.getChildAt(index) as TextView
            val body = sections.getChildAt(index + 1) as ViewGroup
            assertEquals("row $index starts closed", View.GONE, body.visibility)
            assertTrue(row.isClickable)
            assertTrue(row.isFocusable)
            assertTrue(row.minimumHeight >= (48 * density).toInt())
            assertTrue(row.contentDescription.toString().contains("collapsed"))
            row.performClick()
            assertEquals(View.VISIBLE, body.visibility)
            assertTrue(row.contentDescription.toString().contains("expanded"))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                assertEquals("expanded", row.stateDescription.toString())
            }
            row.performClick()
            assertEquals(View.GONE, body.visibility)
            assertTrue(row.contentDescription.toString().contains("collapsed"))
        }
        val firstRow = sections.getChildAt(0) as TextView
        val firstBody = sections.getChildAt(1) as ViewGroup
        firstRow.performClick()
        val shown = buildString {
            fun collect(view: View) {
                if (view is TextView) append(view.text).append('\n')
                if (view is ViewGroup) for (i in 0 until view.childCount) collect(view.getChildAt(i))
            }
            collect(firstBody)
        }
        assertEquals(
            words(assetText("licenses/GPL-3.0-or-later.txt")),
            words(shown),
        )
        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "de")
    fun `German licence list state is read out`() {
        val controller = Robolectric.buildActivity(LicencesActivity::class.java).setup()
        val activity = controller.get()
        val sections = activity.findViewById<LinearLayout>(R.id.licences_sections)
        assertEquals(26, sections.childCount)
        val titles = (0 until sections.childCount step 2)
            .map { (sections.getChildAt(it) as TextView).text.toString() }
        assertTrue(titles.any { it.contains("Wettersymbole nach Grafiken von Riclmbr (CC0 1.0)") })
        val row = sections.getChildAt(0) as TextView
        assertTrue(row.text.toString().contains("Diese App (GPL 3.0 oder später)"))
        assertTrue(row.contentDescription.toString().contains("eingeklappt"))
        row.performClick()
        assertTrue(row.contentDescription.toString().contains("ausgeklappt"))
        assertNotNull(sections.getChildAt(1))
        assertFalse((sections.getChildAt(1) as View).visibility == View.GONE)
        controller.pause().stop().destroy()
    }
}
