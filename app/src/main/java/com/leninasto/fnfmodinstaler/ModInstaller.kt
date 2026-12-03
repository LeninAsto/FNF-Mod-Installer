package com.leninasto.fnfmodinstaler

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.zip.ZipInputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private val modMetadataFileNames = setOf("pack.json", "_polymod_meta.json")

internal data class ZipEntryInfo(
    val path: String,
    val isDirectory: Boolean
)

internal data class ZipInstallPlan(
    val sourceRoot: String,
    val destinationFolderName: String
)

suspend fun extractZipWithProgress(
    context: Context,
    zipUri: Uri,
    targetFolderUri: Uri,
    onProgress: (ProgressState) -> Unit
): Boolean = withContext(Dispatchers.IO) {
    var staging: DocumentFile? = null
    try {
        val linkedDoc = DocumentFile.fromTreeUri(context, targetFolderUri) ?: return@withContext false
        val rootDoc = linkedDoc.findFile("mods")?.takeIf { it.isDirectory } ?: linkedDoc
        val startTime = System.currentTimeMillis()

        val archiveName = getDisplayName(context, zipUri)
        val zipEntries = mutableListOf<ZipEntryInfo>()
        val paths = mutableSetOf<String>()
        val scanBudget = CopyBudget()
        val coroutine = currentCoroutineContext()
        context.contentResolver.openInputStream(zipUri)?.use { is1 ->
            ZipInputStream(is1).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    coroutine.ensureActive()
                    scanBudget.entry()
                    val safePath = normalizeZipEntryPath(entry.name) ?: throw IOException("Unsafe ZIP path")
                    if (!paths.add(safePath)) throw IOException("Duplicate ZIP path")
                    scanBudget.copy(zis, null) {
                        coroutine.ensureActive()
                        if (System.currentTimeMillis() - startTime > 120_000) throw IOException("ZIP scan timed out")
                    }
                    if (!isIgnoredZipPath(safePath)) {
                        zipEntries += ZipEntryInfo(safePath, entry.isDirectory)
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } ?: throw IOException("Cannot read ZIP")

        val installPlan = planZipInstall(zipEntries, archiveName) ?: return@withContext false
        val entrySet = zipEntries.toSet()
        val filePaths = zipEntries.filterNot { it.isDirectory }.map { it.path }.toSet()
        zipEntries.forEach { item ->
            var parent = item.path.parentPath()
            while (parent.isNotEmpty()) {
                if (parent in filePaths) throw IOException("File/directory collision")
                parent = parent.parentPath()
            }
        }
        val modFolder = createModDirectory(rootDoc, installPlan.destinationFolderName) ?: return@withContext false
        staging = modFolder
        val totalEntries = zipEntries.count { it.path.relativeTo(installPlan.sourceRoot) != null }
        if (totalEntries == 0) return@withContext false

        var currentEntry = 0
        val copyBudget = CopyBudget()
        val copiedPaths = mutableSetOf<String>()
        context.contentResolver.openInputStream(zipUri)?.use { is2 ->
            ZipInputStream(is2).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    coroutine.ensureActive()
                    copyBudget.entry()
                    val safePath = normalizeZipEntryPath(entry.name) ?: throw IOException("Unsafe ZIP path")
                    if (!copiedPaths.add(safePath)) throw IOException("Duplicate ZIP path")
                    val relativePath = safePath.relativeTo(installPlan.sourceRoot)
                    if (isIgnoredZipPath(safePath) || relativePath == null) {
                        copyBudget.copy(zis, null) { coroutine.ensureActive() }
                        zis.closeEntry()
                        entry = zis.nextEntry
                        continue
                    }

                    currentEntry++
                    if (ZipEntryInfo(safePath, entry.isDirectory) !in entrySet) throw IOException("Archive changed")
                    val progress = currentEntry.toFloat() / totalEntries
                    val elapsed = System.currentTimeMillis() - startTime
                    val remaining = if (progress > 0) (elapsed / progress - elapsed).toLong() else 0L

                    withContext(Dispatchers.Main) {
                        onProgress(
                            ProgressState(
                                isRunning = true,
                                percentage = progress,
                                currentFile = relativePath.ifEmpty { safePath },
                                timeRemaining = formatTime(remaining),
                                processedUnits = "$currentEntry / $totalEntries items"
                            )
                        )
                    }

                    if (relativePath.isNotEmpty() && entry.isDirectory) {
                        createDirectoryChain(modFolder, relativePath) ?: throw IOException("Cannot create directory")
                        copyBudget.copy(zis, null) { coroutine.ensureActive() }
                    } else if (relativePath.isNotEmpty()) {
                        val fileDoc = createFileChain(modFolder, relativePath) ?: throw IOException("Cannot create file")
                        writeDocument(context, zis, fileDoc.uri, copyBudget)
                    } else copyBudget.copy(zis, null) { coroutine.ensureActive() }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } ?: throw IOException("Cannot read ZIP")
        if (currentEntry != totalEntries) throw IOException("Incomplete installation")
        context.getSharedPreferences("install_dates", Context.MODE_PRIVATE).edit().putLong(modFolder.uri.toString(), System.currentTimeMillis()).apply()
        staging = null
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw e
    } finally {
        staging?.let { deleteIncompleteInstallation(it) }
    }
}

internal fun planZipInstall(entries: List<ZipEntryInfo>, archiveName: String?): ZipInstallPlan? {
    val files = entries.filterNot { it.isDirectory }
    if (files.isEmpty()) return null

    val markerRoots = files
        .filter { it.path.fileName().lowercase(Locale.ROOT) in modMetadataFileNames }
        .map { it.path.parentPath() }
        .distinct()
    if (markerRoots.size > 1) return null

    val sourceRoot = when {
        markerRoots.isNotEmpty() -> markerRoots.minWith(compareBy<String> { it.pathDepth() }.thenBy { it.length })
        files.all { '/' in it.path && it.path.firstSegmentOrNull() == files.first().path.firstSegmentOrNull() } -> files.first().path.firstSegmentOrNull().orEmpty()
        else -> ""
    }

    val destinationName = if (sourceRoot.isNotEmpty()) {
        sourceRoot.fileName()
    } else {
        archiveName?.substringBeforeLast('.', archiveName).orEmpty()
    }

    return ZipInstallPlan(
        sourceRoot = sourceRoot,
        destinationFolderName = sanitizeDocumentName(destinationName).ifBlank { "Mod" }
    )
}

suspend fun copyFolderWithProgress(
    context: Context,
    sourceFolderUri: Uri,
    targetFolderUri: Uri,
    onProgress: (ProgressState) -> Unit
): Boolean = withContext(Dispatchers.IO) {
    var staging: DocumentFile? = null
    try {
        val sourceDoc = DocumentFile.fromTreeUri(context, sourceFolderUri) ?: return@withContext false
        val linked = DocumentFile.fromTreeUri(context, targetFolderUri) ?: return@withContext false
        val targetRoot = linked.findFile("mods")?.takeIf { it.isDirectory } ?: linked
        if (sourceDoc.uri == linked.uri || sourceDoc.uri == targetRoot.uri) return@withContext false
        if (sourceDoc.uri.authority == targetRoot.uri.authority && android.provider.DocumentsContract.isChildDocument(context.contentResolver, sourceDoc.uri, targetRoot.uri)) return@withContext false
        val totalFiles = countFilesRecursive(sourceDoc)
        val currentCount = intArrayOf(1)
        val startTime = System.currentTimeMillis()

        val modFolder = createModDirectory(targetRoot, sourceDoc.name ?: "Mod") ?: return@withContext false
        staging = modFolder
        copyRecursiveWithProgress(context, sourceDoc, modFolder, onProgress, totalFiles, currentCount, startTime, CopyBudget(), 0)
        context.getSharedPreferences("install_dates", Context.MODE_PRIVATE).edit().putLong(modFolder.uri.toString(), System.currentTimeMillis()).apply()
        staging = null
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw e
    } finally {
        staging?.let { deleteIncompleteInstallation(it) }
    }
}

private suspend fun copyRecursiveWithProgress(
    context: Context,
    source: DocumentFile,
    target: DocumentFile,
    onProgress: (ProgressState) -> Unit,
    total: Int,
    current: IntArray,
    startTime: Long,
    budget: CopyBudget,
    depth: Int
) {
    if (depth > 32 || !source.canRead()) throw IOException("Unreadable or deeply nested source")
    val coroutine = currentCoroutineContext()
    source.listFiles().forEach { item ->
        coroutine.ensureActive()
        budget.entry()
        val name = item.name ?: throw IOException("Missing file name")
        if (normalizeZipEntryPath(name) != name || '/' in name) throw IOException("Unsafe file name")
        current[0]++
        val progress = current[0].toFloat() / total
        val elapsed = System.currentTimeMillis() - startTime
        val remaining = if (progress > 0) (elapsed / progress - elapsed).toLong() else 0L

        withContext(Dispatchers.Main) {
            onProgress(
                ProgressState(
                    isRunning = true,
                    percentage = progress,
                    currentFile = item.name ?: "",
                    timeRemaining = formatTime(remaining),
                    processedUnits = "${current[0]} / $total files"
                )
            )
        }

        if (item.isDirectory) {
            val newDir = target.createDirectory(name) ?: throw IOException("Cannot create directory")
            copyRecursiveWithProgress(context, item, newDir, onProgress, total, current, startTime, budget, depth + 1)
        } else {
            val newFile = target.createFile(item.type ?: "application/octet-stream", name) ?: throw IOException("Cannot create file")
            context.contentResolver.openInputStream(item.uri)?.use { input ->
                writeDocument(context, input, newFile.uri, budget)
            } ?: throw IOException("Cannot read file")
        }
    }
}

fun createDirectoryChain(parent: DocumentFile, path: String): DocumentFile? {
    if (normalizeZipEntryPath(path) == null) return null
    var current = parent
    path.split("/").filter { it.isNotEmpty() }.forEach { segment ->
        val next = current.findFile(segment) ?: current.createDirectory(segment)
        if (next == null || !next.isDirectory) return null
        current = next
    }
    return current
}

fun createFileChain(parent: DocumentFile, filePath: String): DocumentFile? {
    if (normalizeZipEntryPath(filePath) == null) return null
    val segments = filePath.split("/")
    val fileName = segments.last()
    val dirPath = segments.dropLast(1).joinToString("/")
    val dir = if (dirPath.isEmpty()) parent else createDirectoryChain(parent, dirPath) ?: return null
    val extension = fileName.substringAfterLast('.', "")
    val mimeType = if (extension.isNotEmpty()) MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream" else "application/octet-stream"
    if (dir.findFile(fileName) != null) return null
    return dir.createFile(mimeType, fileName)
}

private fun isIgnoredZipPath(path: String): Boolean {
    return path == ".DS_Store" ||
        path.startsWith("__MACOSX/") ||
        path.endsWith("/.DS_Store")
}

private fun String.relativeTo(root: String): String? {
    return when {
        root.isEmpty() -> this
        this == root -> ""
        startsWith("$root/") -> removePrefix("$root/")
        else -> null
    }
}

private fun String.fileName(): String = substringAfterLast("/")

private fun String.parentPath(): String = substringBeforeLast("/", "")

private fun String.firstSegmentOrNull(): String? = split("/").firstOrNull { it.isNotBlank() }

private fun String.pathDepth(): Int = if (isEmpty()) 0 else count { it == '/' } + 1

private fun sanitizeDocumentName(name: String): String {
    return name
        .replace(Regex("""[\\/:*?"<>|]"""), "_")
        .trim()
        .trim('.')
}

private fun uniqueDirectoryName(parent: DocumentFile, preferredName: String): String {
    val baseName = sanitizeDocumentName(preferredName).ifBlank { "Mod" }
    val existing = parent.findFile(baseName)
    if (existing == null) return baseName

    for (index in 2..100) {
        val candidate = "$baseName ($index)"
        if (parent.findFile(candidate) == null) {
            return candidate
        }
    }
    throw IOException("Too many mods with the same name")
}

internal fun createModDirectory(parent: DocumentFile, preferredName: String): DocumentFile? {
    return parent.createDirectory(uniqueDirectoryName(parent, preferredName))
}

private fun getDisplayName(context: Context, uri: Uri): String? {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIndex >= 0 && cursor.moveToFirst()) {
            return cursor.getString(nameIndex)
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')
}
