// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/** Test-only PNG encoder for validator and provider tests. */
object TestPng {
    private fun chunk(type: String, data: ByteArray): ByteArray {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        val out = ByteArrayOutputStream()
        val header = ByteArrayOutputStream()
        DataOutputStream(header).use { it.writeInt(data.size) }
        out.write(header.toByteArray())
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        val trailer = ByteArrayOutputStream()
        DataOutputStream(trailer).use { it.writeInt(crc.value.toInt()) }
        out.write(trailer.toByteArray())
        return out.toByteArray()
    }

    fun rgba(width: Int, height: Int, pixel: (x: Int, y: Int) -> IntArray): ByteArray {
        val raw = ByteArrayOutputStream()
        for (y in 0 until height) {
            raw.write(0)
            for (x in 0 until width) {
                val (r, g, b, a) = pixel(x, y)
                raw.write(r)
                raw.write(g)
                raw.write(b)
                raw.write(a)
            }
        }
        val compressed = ByteArrayOutputStream()
        val deflater = Deflater()
        try {
            deflater.setInput(raw.toByteArray())
            deflater.finish()
            val buffer = ByteArray(1024)
            while (!deflater.finished()) {
                val count = deflater.deflate(buffer)
                compressed.write(buffer, 0, count)
            }
        } finally {
            deflater.end()
        }
        val ihdr = ByteArrayOutputStream()
        DataOutputStream(ihdr).use {
            it.writeInt(width)
            it.writeInt(height)
            it.writeByte(8)
            it.writeByte(6)
            it.writeByte(0)
            it.writeByte(0)
            it.writeByte(0)
        }
        val out = ByteArrayOutputStream()
        out.write(
            byteArrayOf(
                0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            ),
        )
        out.write(chunk("IHDR", ihdr.toByteArray()))
        out.write(chunk("IDAT", compressed.toByteArray()))
        out.write(chunk("IEND", ByteArray(0)))
        return out.toByteArray()
    }

    fun solid(width: Int, height: Int, r: Int, g: Int, b: Int, a: Int = 255): ByteArray =
        rgba(width, height) { _, _ -> intArrayOf(r, g, b, a) }

    fun corruptChunkCrc(bytes: ByteArray, chunkType: String): ByteArray {
        val out = bytes.copyOf()
        var pos = 8
        while (pos + 12 <= out.size) {
            val length = ((out[pos].toInt() and 0xFF) shl 24) or
                ((out[pos + 1].toInt() and 0xFF) shl 16) or
                ((out[pos + 2].toInt() and 0xFF) shl 8) or
                (out[pos + 3].toInt() and 0xFF)
            val type = String(out, pos + 4, 4, Charsets.US_ASCII)
            if (type == chunkType) {
                val crcLast = pos + 8 + length + 3
                out[crcLast] = (out[crcLast].toInt() xor 0xFF).toByte()
                return out
            }
            pos += 12 + length
        }
        error("chunk $chunkType not found")
    }
}

/** Loads PNG/JSON test fixtures from app assets. */
object PackTestSupport {
    fun loadAssetPack(context: Context, root: String = IconPackStore.ASSET_PACK_DIR): MutableMap<String, ByteArray> {
        val files = LinkedHashMap<String, ByteArray>()
        val assets = context.assets
        fun visit(assetPath: String, relativePath: String) {
            val entries = assets.list(assetPath)
            if (entries.isNullOrEmpty()) {
                files[relativePath] = assets.open(assetPath).use { it.readBytes() }
                return
            }
            entries.forEach { entry ->
                val childAsset = "$assetPath/$entry"
                val childRelative = if (relativePath.isEmpty()) entry else "$relativePath/$entry"
                visit(childAsset, childRelative)
            }
        }
        visit(root, "")
        return files
    }

    fun packJson(
        name: String,
        author: String = "upbox-org",
        license: String = "GPL-3.0-or-later",
    ): ByteArray {
        return """
            {"format":"bitweather-iconpack","version":1,"name":"$name",
             "author":"$author","license":"$license"}
        """.trimIndent().toByteArray(Charsets.UTF_8)
    }
}
