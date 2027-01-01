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
        BuiltinIconPack("syed", "iconpack-syed"),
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
        if (isCustomActive()) return installedMetadata()
        return builtinMetadata(activeBuiltinId() ?: BuiltinIconPacks.DEFAULT_ID)
    }

    fun builtinMetadata(id: String): IconPackMetadata? {
        val builtin = BuiltinIconPacks.byId(id) ?: return null
        val bytes = readBoundedAsset("${builtin.assetDir}/${IconPackFormat.PACK_JSON}", IconPackFormat.PACK_JSON)
            ?: return null
        return IconPackValidator.validatePackJson(bytes).first
    }

    fun installedMetadata(): IconPackMetadata? {
        if (!hasInstalledPack()) return null
        val bytes = readBoundedFile(File(customDir, IconPackFormat.PACK_JSON), IconPackFormat.PACK_JSON)
            ?: return null
        return IconPackValidator.validateInstalledPackJson(bytes).first
    }

    /** Validation issues of the installed pack.json, read with the import limit. */
    fun installedPackJsonIssues(): List<IconPackIssue> {
        if (!hasInstalledPack()) return emptyList()
        val file = File(customDir, IconPackFormat.PACK_JSON)
        val result = try {
            file.inputStream().use { input ->
                BoundedRead.read(
                    input,
                    IconPackFormat.MAX_TEXT_BYTES,
                    allowExactLimit = true,
                )
            }
        } catch (_: IOException) {
            return emptyList()
        }
        if (result.overflow) return listOf(IconPackValidator.oversizedPackJsonIssue())
        return IconPackValidator.validateInstalledPackJson(result.bytes).second
    }

    /** Reads an allowed file from the active pack, falling back to the default asset pack. */
    fun readActiveFile(relativePath: String): ByteArray? {
        if (!IconPackFormat.isAllowedPath(relativePath)) return null
        val customActive = isCustomActive()
        if (customActive && installedMetadata() != null) {
            readBoundedFile(File(customDir, relativePath), relativePath)?.let { return it }
        }
        val selection = if (customActive) BuiltinIconPacks.DEFAULT_ID else activeBuiltinId()
        val assetDir = BuiltinIconPacks.byId(selection)?.assetDir ?: ASSET_PACK_DIR
        return readBoundedAsset("$assetDir/$relativePath", relativePath)
    }

    /** Edge length of the larger weather drawings of [selection], 0 without them. */
    fun largeWeatherSize(selection: String): Int {
        val metadata = if (selection == ACTIVE_CUSTOM) {
            if (hasInstalledPack()) installedMetadata() else null
        } else {
            builtinMetadata(selection)
        } ?: return 0
        if (metadata.version != IconPackFormat.VERSION_LARGE) return 0
        return metadata.largeWeatherSize ?: 0
    }

    /** The larger drawing for a weather/ file of [selection]. */
    fun readLargeWeatherForSelection(selection: String, weatherPath: String): ByteArray? {
        if (!IconPackFormat.isPngPath(weatherPath)) return null
        if (largeWeatherSize(selection) <= 0) return null
        val name = weatherPath.removePrefix("${IconPackFormat.WEATHER_DIR}/")
        val largePath = "${IconPackFormat.LARGE_WEATHER_DIR}/$name"
        if (largePath !in IconPackFormat.LARGE_WEATHER_FILES) return null
        if (selection == ACTIVE_CUSTOM) {
            return readBoundedFile(File(customDir, largePath), largePath)
        }
        val assetDir = BuiltinIconPacks.byId(selection)?.assetDir ?: return null
        return readBoundedAsset("$assetDir/$largePath", largePath)
    }

    /** Edge length of the larger weather drawings of the active pack, 0 without them. */
    fun activeLargeWeatherSize(): Int = largeWeatherSize(activeSelection())

    /** The larger drawing for a weather/ file of the active pack. */
    fun readActiveLargeWeather(weatherPath: String): ByteArray? =
        readLargeWeatherForSelection(activeSelection(), weatherPath)

    /** Reads an allowed file from a specific selection without changing the active pack. */
    fun readFileForSelection(selection: String, relativePath: String): ByteArray? {
        if (!IconPackFormat.isAllowedPath(relativePath)) return null
        if (selection == ACTIVE_CUSTOM) {
            return readBoundedFile(File(customDir, relativePath), relativePath)
        }
        val assetDir = BuiltinIconPacks.byId(selection)?.assetDir ?: return null
        return readBoundedAsset("$assetDir/$relativePath", relativePath)
    }

    private fun readBoundedFile(file: File, relativePath: String): ByteArray? {
        if (!file.isFile) return null
        return try {
            file.inputStream().use { input ->
                val png = IconPackFormat.isPngPathForAnyVersion(relativePath)
                val result = BoundedRead.read(
                    input,
                    if (png) IconPackFormat.MAX_PNG_BYTES else IconPackFormat.MAX_TEXT_BYTES,
                    allowExactLimit = !png,
                )
                if (result.overflow) null else result.bytes
            }
        } catch (_: IOException) {
            null
        }
    }

    private fun readBoundedAsset(assetPath: String, relativePath: String): ByteArray? {
        return try {
            appContext.assets.open(assetPath).use { input ->
                val png = IconPackFormat.isPngPathForAnyVersion(relativePath)
                val result = BoundedRead.read(
                    input,
                    if (png) IconPackFormat.MAX_PNG_BYTES else IconPackFormat.MAX_TEXT_BYTES,
                    allowExactLimit = !png,
                )
                if (result.overflow) null else result.bytes
            }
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
        val contents = try {
            SafTreeReader.read(appContext.contentResolver, treeUri)
        } catch (e: WrongFolderException) {
            return IconPackInstallResult.Failure(
                listOf(
                    IconPackIssue(
                        path = ".",
                        rule = "wrong-folder",
                        message = "This folder has no pack.json. Choose the folder that " +
                            "contains pack.json directly.",
                        fix = "",
                    ),
                ),
            )
        } catch (e: TooManyFilesException) {
            return IconPackInstallResult.Failure(
                listOf(
                    IconPackIssue(
                        path = ".",
                        rule = "too-many-files",
                        message = "folder contains ${e.count} files; an icon pack may have " +
                            "at most ${IconPackFormat.MAX_FILES} files.",
                        fix = "remove extra files; an icon pack needs pack.json and 39 PNGs, " +
                            "or 65 with weather-large/ in version 2, plus optional readme " +
                            "and licence files.",
                    ),
                ),
            )
        } catch (e: Exception) {
            val detail = e.message?.trim().orEmpty().takeIf {
                it.isNotEmpty() && it != e.javaClass.simpleName
            } ?: "the system folder picker could not read the folder."
            return IconPackInstallResult.Failure(
                listOf(
                    IconPackIssue(
                        path = ".",
                        rule = "folder",
                        message = "Could not read the selected folder: " +
                            IconPackFormat.shortenForMessage(detail) + ".",
                        fix = "choose the icon pack folder again and make sure it is accessible.",
                    ),
                ),
            )
        }
        return install(contents.files, contents.oversized)
    }

    /** Validates and installs a pack from an in-memory file map (paths use '/'). */
    fun install(files: Map<String, ByteArray>): IconPackInstallResult =
        install(files, emptySet())

    internal fun install(
        files: Map<String, ByteArray>,
        oversized: Set<String>,
    ): IconPackInstallResult {
        val validation = IconPackValidator.validate(files, oversized)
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
                if (!IconPackFormat.isAllowedPath(
                        relativePath,
                        metadata.version,
                        metadata.largeWeatherSize,
                    )
                ) {
                    continue
                }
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

    private class WrongFolderException : IOException()

    private class TooManyFilesException(val count: Int) : IOException()

    internal data class SafTreeContents(
        val files: Map<String, ByteArray>,
        val oversized: Set<String>,
    )

    private object SafTreeReader {
        private const val MAX_DEPTH = 8

        fun read(resolver: ContentResolver, treeUri: Uri): SafTreeContents {
            val rootId = DocumentsContract.getTreeDocumentId(treeUri)
                ?: throw IOException("the selected folder has no document id")
            val rootChildren = listChildren(resolver, treeUri, rootId)
            val hasPackJson = rootChildren.any { child ->
                !child.isDirectory && child.name == IconPackFormat.PACK_JSON
            }
            if (!hasPackJson) throw WrongFolderException()

            val files = LinkedHashMap<String, ByteArray>()
            val oversized = LinkedHashSet<String>()
            val visited = HashSet<String>()
            var fileCount = 0
            var tooMany = false

            fun readAllowed(
                documentUri: Uri,
                relativePath: String,
            ) {
                val png = IconPackFormat.isPngPathForAnyVersion(relativePath)
                val result = resolver.openInputStream(documentUri)?.use { input ->
                    BoundedRead.read(
                        input,
                        if (png) IconPackFormat.MAX_PNG_BYTES else IconPackFormat.MAX_TEXT_BYTES,
                        allowExactLimit = !png,
                    )
                } ?: throw IOException("cannot open ${IconPackFormat.shortenForMessage(relativePath)}")
                if (result.overflow) {
                    oversized += relativePath
                    files[relativePath] = ByteArray(0)
                } else {
                    files[relativePath] = result.bytes
                }
            }

            fun visit(documentId: String, prefix: String, depth: Int, children: List<Child>) {
                if (!visited.add(documentId)) return
                if (depth > MAX_DEPTH) {
                    throw IOException("folder nesting is too deep (limit $MAX_DEPTH levels)")
                }
                for (child in children) {
                    val name = child.name
                    if (IconPackFormat.isIgnoredName(name)) continue
                    val relativePath = if (prefix.isEmpty()) name else "$prefix/$name"
                    if (child.isDirectory) {
                        val childChildren = listChildren(resolver, treeUri, child.id)
                        if (depth + 1 > MAX_DEPTH) {
                            throw IOException("folder nesting is too deep (limit $MAX_DEPTH levels)")
                        }
                        visit(child.id, relativePath, depth + 1, childChildren)
                    } else {
                        fileCount++
                        if (fileCount > IconPackFormat.MAX_FILES) {
                            tooMany = true
                            continue
                        }
                        if (IconPackFormat.isAllowedPath(relativePath) ||
                            IconPackFormat.isPngPathForAnyVersion(relativePath)
                        ) {
                            val documentUri =
                                DocumentsContract.buildDocumentUriUsingTree(treeUri, child.id)
                            readAllowed(documentUri, relativePath)
                        } else {
                            files[relativePath] = ByteArray(0)
                        }
                    }
                }
            }

            visit(rootId, "", 0, rootChildren)
            if (tooMany) throw TooManyFilesException(fileCount)
            return SafTreeContents(files, oversized)
        }

        private data class Child(
            val id: String,
            val name: String,
            val isDirectory: Boolean,
        )

        private fun listChildren(
            resolver: ContentResolver,
            treeUri: Uri,
            documentId: String,
        ): List<Child> {
            val childrenUri =
                DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            )
            val cursor = resolver.query(childrenUri, projection, null, null, null)
                ?: throw IOException("the system picker returned no folder listing")
            val children = mutableListOf<Child>()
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
                    children += Child(
                        id = childId,
                        name = name,
                        isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                    )
                }
            }
            return children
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
