// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.io.IOException

/** One icon pack compiled into the APK assets. */
data class BuiltinIconPack(
    val id: String,
    val assetDir: String,
)

object BuiltinIconPacks {
    const val DEFAULT_ID = "default"
    val ALL: List<BuiltinIconPack> = listOf(
        BuiltinIconPack(DEFAULT_ID, "iconpack"),
        BuiltinIconPack("mono", "iconpack-mono"),
        BuiltinIconPack("dark", "iconpack-dark"),
    )

    fun byId(id: String?): BuiltinIconPack? = ALL.firstOrNull { it.id == id }
}

sealed class IconPackInstallResult {
    data class Success(val metadata: IconPackMetadata) : IconPackInstallResult()
    data class Failure(val issues: List<IconPackIssue>) : IconPackInstallResult()
}

/**
 * Manages the active icon pack. The built-in default pack lives in assets;
 * a validated user pack is copied atomically into app-private storage. Any
 * validation or storage error leaves the previously active pack untouched.
 */
class IconPackStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val packsDir = File(appContext.filesDir, PACKS_DIR)
    private val customDir = File(packsDir, CUSTOM_DIR)

    /** Whether an installed user pack is available on disk (even when a built-in is active). */
    fun hasInstalledPack(): Boolean = File(customDir, IconPackFormat.PACK_JSON).isFile

    /** Selected pack id: a built-in id or "custom" for the installed user pack. */
    fun activeSelection(): String {
        val stored = prefs.getString(KEY_ACTIVE, ACTIVE_DEFAULT)
        if (stored == ACTIVE_CUSTOM) {
            return if (hasInstalledPack()) ACTIVE_CUSTOM else BuiltinIconPacks.DEFAULT_ID
        }
        return if (BuiltinIconPacks.byId(stored) != null) stored!! else BuiltinIconPacks.DEFAULT_ID
    }

    fun activeBuiltinId(): String? = activeSelection().takeIf { it != ACTIVE_CUSTOM }

    fun isCustomActive(): Boolean = activeSelection() == ACTIVE_CUSTOM

    fun activeMetadata(): IconPackMetadata? {
        val bytes = readActiveFile(IconPackFormat.PACK_JSON) ?: return null
        return IconPackValidator.validatePackJson(bytes).first
    }

    fun builtinMetadata(id: String): IconPackMetadata? {
        val builtin = BuiltinIconPacks.byId(id) ?: return null
        val bytes = try {
            appContext.assets.open("${builtin.assetDir}/${IconPackFormat.PACK_JSON}")
                .use { it.readBytes() }
        } catch (_: IOException) {
            return null
        }
        return IconPackValidator.validatePackJson(bytes).first
    }

    fun installedMetadata(): IconPackMetadata? {
        if (!hasInstalledPack()) return null
        val bytes = runCatching {
            File(customDir, IconPackFormat.PACK_JSON).readBytes()
        }.getOrNull() ?: return null
        return IconPackValidator.validatePackJson(bytes).first
    }

    /** Reads an allowed file from the active pack, falling back to the default asset pack. */
    fun readActiveFile(relativePath: String): ByteArray? {
        if (!IconPackFormat.isAllowedPath(relativePath)) return null
        if (isCustomActive()) {
            val file = File(customDir, relativePath)
            if (file.isFile) {
                return runCatching { file.readBytes() }.getOrNull()
            }
        }
        val assetDir = BuiltinIconPacks.byId(activeBuiltinId())?.assetDir ?: ASSET_PACK_DIR
        return try {
            appContext.assets.open("$assetDir/$relativePath").use { it.readBytes() }
        } catch (_: IOException) {
            null
        }
    }

    /** Reads an allowed file from a specific selection without changing the active pack. */
    fun readFileForSelection(selection: String, relativePath: String): ByteArray? {
        if (!IconPackFormat.isAllowedPath(relativePath)) return null
        if (selection == ACTIVE_CUSTOM) {
            val file = File(customDir, relativePath)
            if (file.isFile) {
                return runCatching { file.readBytes() }.getOrNull()
            }
            return null
        }
        val assetDir = BuiltinIconPacks.byId(selection)?.assetDir ?: return null
        return try {
            appContext.assets.open("$assetDir/$relativePath").use { it.readBytes() }
        } catch (_: IOException) {
            null
        }
    }

    /** Activates one of the built-in packs while keeping any installed user pack. */
    fun selectBuiltin(id: String): Boolean {
        val builtin = BuiltinIconPacks.byId(id) ?: return false
        val changed = activeSelection() != builtin.id
        prefs.edit().putString(KEY_ACTIVE, builtin.id).commit()
        if (changed) {
            WeatherDataProvider.notifyChanged(appContext)
            org.upbox.weatherwidget.BitweatherWidgetProvider.updateAllWidgets(appContext)
        }
        return true
    }

    /** Activates the installed user pack if one is present. */
    fun selectInstalled(): Boolean {
        if (!hasInstalledPack()) return false
        val changed = activeSelection() != ACTIVE_CUSTOM
        prefs.edit().putString(KEY_ACTIVE, ACTIVE_CUSTOM).commit()
        if (changed) {
            WeatherDataProvider.notifyChanged(appContext)
            org.upbox.weatherwidget.BitweatherWidgetProvider.updateAllWidgets(appContext)
        }
        return true
    }

    fun installFromTree(treeUri: Uri): IconPackInstallResult {
        val files = try {
            SafTreeReader.read(appContext.contentResolver, treeUri)
        } catch (e: Exception) {
            return IconPackInstallResult.Failure(
                listOf(
                    IconPackIssue(
                        path = ".",
                        rule = "folder",
                        message = "Could not read the selected folder: " +
                            (e.message ?: e.javaClass.simpleName) + ".",
                        fix = "choose the icon pack folder again and make sure it is accessible.",
                    ),
                ),
            )
        }
        return install(files)
    }

    /** Validates and installs a pack from an in-memory file map (paths use '/'). */
    fun install(files: Map<String, ByteArray>): IconPackInstallResult {
        val validation = IconPackValidator.validate(files)
        val metadata = validation.metadata
        if (!validation.valid || metadata == null) {
            val issues = validation.issues.ifEmpty {
                listOf(
                    IconPackIssue(
                        path = ".",
                        rule = "folder",
                        message = "The selected folder is not a valid icon pack.",
                        fix = "check the pack with scripts/validate_iconpack.py and try again.",
                    ),
                )
            }
            return IconPackInstallResult.Failure(issues)
        }

        val temp = File(packsDir, "custom.tmp-${System.nanoTime()}")
        val backup = File(packsDir, "custom.bak-${System.nanoTime()}")
        var movedOld = false
        var installedNew = false
        try {
            if (!packsDir.exists() && !packsDir.mkdirs()) {
                throw IOException("cannot create the icon pack storage folder")
            }
            if (temp.exists()) temp.deleteRecursively()
            if (!temp.mkdirs()) throw IOException("cannot create a temporary icon pack folder")
            for ((relativePath, bytes) in files) {
                if (!IconPackFormat.isAllowedPath(relativePath)) continue
                val target = File(temp, relativePath)
                target.parentFile?.mkdirs()
                target.writeBytes(bytes)
            }
            if (customDir.exists()) {
                if (!customDir.renameTo(backup)) {
                    throw IOException("cannot move the previous icon pack aside")
                }
                movedOld = true
            }
            if (!temp.renameTo(customDir)) {
                throw IOException("cannot activate the new icon pack folder")
            }
            installedNew = true
            val committed = prefs.edit().putString(KEY_ACTIVE, ACTIVE_CUSTOM).commit()
            if (!committed) throw IOException("cannot save the active icon pack setting")
            backup.deleteRecursively()
            WeatherDataProvider.notifyChanged(appContext)
            org.upbox.weatherwidget.BitweatherWidgetProvider.updateAllWidgets(appContext)
            return IconPackInstallResult.Success(metadata)
        } catch (e: Exception) {
            if (installedNew) customDir.deleteRecursively()
            if (movedOld && backup.exists()) {
                backup.renameTo(customDir)
            }
            temp.deleteRecursively()
            return IconPackInstallResult.Failure(
                listOf(
                    IconPackIssue(
                        path = ".",
                        rule = "storage",
                        message = "Could not save the icon pack to app storage: " +
                            (e.message ?: e.javaClass.simpleName) +
                            ". The previous pack was kept.",
                        fix = "free some app storage space or try another folder.",
                    ),
                ),
            )
        }
    }

    fun resetToDefault() {
        prefs.edit().putString(KEY_ACTIVE, ACTIVE_DEFAULT).commit()
        customDir.deleteRecursively()
        WeatherDataProvider.notifyChanged(appContext)
        org.upbox.weatherwidget.BitweatherWidgetProvider.updateAllWidgets(appContext)
    }

    private object SafTreeReader {
        private const val MAX_DEPTH = 8
        private const val MAX_FILES = 1000

        fun read(resolver: ContentResolver, treeUri: Uri): Map<String, ByteArray> {
            val rootId = DocumentsContract.getTreeDocumentId(treeUri)
                ?: throw IOException("the selected folder has no document id")
            val files = LinkedHashMap<String, ByteArray>()
            val visited = HashSet<String>()

            fun visit(documentId: String, prefix: String, depth: Int) {
                if (!visited.add(documentId)) return
                if (depth > MAX_DEPTH) {
                    throw IOException("folder nesting is too deep (limit $MAX_DEPTH levels)")
                }
                val childrenUri =
                    DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                )
                val cursor = resolver.query(childrenUri, projection, null, null, null)
                    ?: throw IOException("the system picker returned no folder listing")
                cursor.use {
                    val idColumn =
                        it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameColumn =
                        it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeColumn =
                        it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    while (it.moveToNext()) {
                        val childId = it.getString(idColumn) ?: continue
                        val name = it.getString(nameColumn).orEmpty()
                        val mime = it.getString(mimeColumn)
                        val relativePath = if (prefix.isEmpty()) name else "$prefix/$name"
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            visit(childId, relativePath, depth + 1)
                        } else {
                            if (files.size >= MAX_FILES) {
                                throw IOException("folder contains more than $MAX_FILES files")
                            }
                            files[relativePath] = if (IconPackFormat.isAllowedPath(relativePath)) {
                                val documentUri =
                                    DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                                resolver.openInputStream(documentUri)?.use { input ->
                                    input.readBytes()
                                } ?: throw IOException("cannot open $relativePath")
                            } else {
                                ByteArray(0)
                            }
                        }
                    }
                }
            }

            visit(rootId, "", 0)
            return files
        }
    }

    companion object {
        const val PREFS_NAME = "icon_pack_settings"
        const val ASSET_PACK_DIR = "iconpack"
        private const val PACKS_DIR = "iconpacks"
        private const val CUSTOM_DIR = "custom"
        private const val KEY_ACTIVE = "active"
        private const val ACTIVE_DEFAULT = "default"
        private const val ACTIVE_CUSTOM = "custom"
    }
}
