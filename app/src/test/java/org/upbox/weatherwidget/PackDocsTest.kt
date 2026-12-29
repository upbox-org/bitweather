// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PackDocsTest {

    @Test
    fun `every file named in ICONPACK_FORMAT exists in the example pack`() {
        val root = repoRoot()
        val doc = File(root, "docs/ICONPACK_FORMAT.md").readText()
        val example = File(root, "docs/examples/iconpack-example")

        val weather = Regex("""weather/[A-Z][A-Z0-9_]*_(?:day|night)\.png""")
            .findAll(doc)
            .map { it.value }
            .toSet()
        val metric = Regex("""metric/[a-z_]+\.png""")
            .findAll(doc)
            .map { it.value }
            .toSet()
        assertEquals("doc should name all 26 weather files", 26, weather.size)
        assertEquals("doc should name all 13 metric files", 13, metric.size)
        val named = weather + metric + setOf("pack.json", "README.md", "LICENSE")
        named.forEach { path ->
            assertTrue("missing in example pack: $path", File(example, path).isFile)
        }
        named.forEach { path ->
            assertTrue("doc should mention $path", doc.contains(path))
        }
    }

    @Test
    fun `example pack passes the Kotlin validator`() {
        val example = File(repoRoot(), "docs/examples/iconpack-example")
        val files = LinkedHashMap<String, ByteArray>()
        example.walkTopDown().filter { it.isFile }.forEach { file ->
            files[file.relativeTo(example).invariantSeparatorsPath] = file.readBytes()
        }
        val result = org.upbox.weatherwidget.data.IconPackValidator.validate(files)
        assertTrue("example pack issues: ${result.issues}", result.valid)
    }

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "docs/ICONPACK_FORMAT.md").isFile) return dir
            dir = dir.parentFile
        }
        error("cannot locate repository root from ${System.getProperty("user.dir")}")
    }
}
