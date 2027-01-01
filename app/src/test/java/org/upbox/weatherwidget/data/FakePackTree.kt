// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowContentResolver
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.function.Supplier

/** In-memory SAF tree for streaming import tests. */
class FakePackTree {
    val dirs = linkedSetOf("root", "root/weather", "root/metric")
    val files = linkedMapOf<String, () -> InputStream?>()
    val queries = mutableListOf<String>()
    var queryFailure: Throwable? = null

    fun dir(path: String) {
        var current = "root"
        for (part in path.split('/')) {
            if (part.isEmpty()) continue
            current = "$current/$part"
            dirs += current
        }
    }

    fun file(path: String, content: ByteArray) {
        val dir = path.substringBeforeLast('/', "")
        if (dir.isNotEmpty()) dir(dir)
        files["root/$path"] = { ByteArrayInputStream(content) }
    }

    fun file(path: String, supplier: () -> InputStream?) {
        val dir = path.substringBeforeLast('/', "")
        if (dir.isNotEmpty()) dir(dir)
        files["root/$path"] = supplier
    }

    fun install(context: Context): Uri {
        val authority = AUTHORITY
        val treeUri = DocumentsContract.buildTreeDocumentUri(authority, "root")
        Provider.nodes = this
        val provider = Provider()
        provider.attachInfo(context, ProviderInfo().apply { this.authority = authority })
        ShadowContentResolver.registerProviderInternal(authority, provider)
        val shadow = Shadows.shadowOf(context.contentResolver) as ShadowContentResolver
        for ((id, supplier) in files) {
            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
            shadow.registerInputStreamSupplier(uri, Supplier { supplier() })
        }
        return treeUri
    }

    class Provider : ContentProvider() {
        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val tree = nodes
            val parentId = DocumentsContract.getDocumentId(uri)
            tree.queries += parentId
            tree.queryFailure?.let { throw it }
            val cursor = MatrixCursor(
                arrayOf(
                    Document.COLUMN_DOCUMENT_ID,
                    Document.COLUMN_DISPLAY_NAME,
                    Document.COLUMN_MIME_TYPE,
                ),
            )
            val dirIds = tree.dirs.filter { it != parentId && it.substringBeforeLast('/', "") == parentId }
            val fileIds = tree.files.keys.filter { it.substringBeforeLast('/', "") == parentId }
            (dirIds + fileIds).sortedBy { it.substringAfterLast('/') }.forEach { id ->
                val name = id.substringAfterLast('/')
                val mime = if (id in tree.dirs) Document.MIME_TYPE_DIR else "application/octet-stream"
                cursor.addRow(arrayOf(id, name, mime))
            }
            return cursor
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ) = 0

        companion object {
            var nodes: FakePackTree = FakePackTree()
        }
    }

    companion object {
        const val AUTHORITY = "test.packfolders"

        fun fromAssetPack(context: Context, root: String = IconPackStore.ASSET_PACK_DIR): FakePackTree {
            val tree = FakePackTree()
            for ((path, bytes) in PackTestSupport.loadAssetPack(context, root)) {
                tree.file(path, bytes)
            }
            return tree
        }
    }
}

class EndlessInputStream : InputStream() {
    @Volatile
    var bytesRead: Long = 0

    override fun read(): Int {
        bytesRead++
        return 'x'.code
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        buffer.fill('x'.code.toByte(), offset, offset + length)
        bytesRead += length
        return length
    }
}
