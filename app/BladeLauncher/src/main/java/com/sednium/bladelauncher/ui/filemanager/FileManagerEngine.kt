/*
 * Blade Launcher
 * Copyright (C) 2025-2026 Sednium Technologies and Zalith Launcher 2 contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.sednium.bladelauncher.ui.filemanager

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class SortBy {
    NAME,
    SIZE,
    DATE,
    TYPE
}

enum class ConflictResolution {
    REPLACE,
    KEEP_BOTH,
    SKIP
}

data class FileEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val extension: String,
    val isHidden: Boolean,
    val itemCount: Int? = null
) {
    val file: File get() = File(path)
    val isArchive: Boolean get() = FileManagerEngine.isArchiveName(name)
    val isTextEditable: Boolean get() = !isDirectory && FileManagerEngine.isTextEditableName(name)
}

data class FileProperties(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val itemCount: Int,
    val lastModified: Long,
    val mimeType: String,
    val isReadable: Boolean,
    val isWritable: Boolean,
    val isHidden: Boolean
)

data class FileOpProgress(
    val current: Int,
    val total: Int,
    val currentName: String
)

data class FileTextContent(
    val text: String,
    val truncated: Boolean,
    val totalBytes: Long
)

data class BreadcrumbSegment(
    val label: String,
    val path: String
)

data class QuickShortcut(
    val label: String,
    val relativePath: String,
    val path: String,
    val exists: Boolean
)

data class MoveRecord(
    val originalPath: String,
    val movedPath: String
)

data class BatchOpResult(
    val affectedCount: Int,
    val skippedCount: Int,
    val errors: List<String>,
    val moveRecords: List<MoveRecord> = emptyList()
)

object FileManagerEngine {

    const val DEFAULT_MAX_TEXT_BYTES = 512L * 1024L // 512 KB safe viewer/editor window

    private val ARCHIVE_EXTENSIONS = setOf("zip", "mrpack")

    private val TEXT_EXTENSIONS = setOf(
        "txt", "json", "json5", "toml", "cfg", "conf", "ini", "properties",
        "log", "yml", "yaml", "xml", "mcmeta", "md", "sh", "snbt", "lang",
        "csv", "tsv", "bat", "gradle", "kts", "java", "kt", "js", "ts",
        "css", "html", "htm", "sql", "fsh", "vsh", "glsl", "options", "info"
    )

    val DEFAULT_SHORTCUT_FOLDERS = listOf(
        "mods" to "mods",
        "saves" to "saves",
        "resourcepacks" to "resourcepacks",
        "shaderpacks" to "shaderpacks",
        "config" to "config",
        "logs" to "logs"
    )

    fun isArchiveName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in ARCHIVE_EXTENSIONS
    }

    fun isTextEditableName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        if (lower == "options.txt" || lower == "servers.dat.old" || lower == "latest.log") return true
        val ext = lower.substringAfterLast('.', "")
        return ext in TEXT_EXTENSIONS
    }

    fun guessMimeType(file: File): String {
        if (file.isDirectory) return "inode/directory"
        return when (file.extension.lowercase(Locale.ROOT)) {
            "txt", "log", "properties", "cfg", "conf", "ini", "toml", "yaml", "yml", "mcmeta", "md", "fsh", "vsh", "glsl", "snbt", "lang" -> "text/plain"
            "json", "json5" -> "application/json"
            "xml" -> "application/xml"
            "html", "htm" -> "text/html"
            "csv" -> "text/csv"
            "zip", "mrpack" -> "application/zip"
            "jar" -> "application/java-archive"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "svg" -> "image/svg+xml"
            "ogg" -> "audio/ogg"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "mp4" -> "video/mp4"
            "pdf" -> "application/pdf"
            else -> "application/octet-stream"
        }
    }

    fun validateName(rawName: String): String {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Name cannot be empty")
        if (trimmed == "." || trimmed == "..") throw IllegalArgumentException("Invalid name: $trimmed")
        if (trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains('\u0000')) {
            throw IllegalArgumentException("Name cannot contain path separators")
        }
        return trimmed
    }

    fun isSameOrDescendant(ancestor: File, candidate: File): Boolean {
        val ancPath = ancestor.canonicalPath
        val candPath = candidate.canonicalPath
        return candPath == ancPath || candPath.startsWith(ancPath + File.separator)
    }

    fun safeChild(parent: File, name: String): File {
        val validated = validateName(name)
        val parentCanonical = parent.canonicalFile
        val child = File(parentCanonical, validated).canonicalFile
        if (!child.path.startsWith(parentCanonical.path + File.separator)) {
            throw SecurityException("Path traversal blocked for: $name")
        }
        return child
    }

    fun resolveUniqueName(parent: File, desiredName: String): File {
        val initial = File(parent, desiredName)
        if (!initial.exists()) return initial

        val isDir = initial.isDirectory
        val dotIndex = if (isDir) -1 else desiredName.lastIndexOf('.')
        val base = if (dotIndex > 0) desiredName.substring(0, dotIndex) else desiredName
        val ext = if (dotIndex > 0) desiredName.substring(dotIndex) else ""

        var index = 1
        while (true) {
            val candidate = File(parent, "$base ($index)$ext")
            if (!candidate.exists()) return candidate
            index++
        }
    }

    fun resolveTargetFile(destDir: File, desiredName: String, resolution: ConflictResolution): File? {
        val direct = safeChild(destDir, desiredName)
        if (!direct.exists()) return direct
        return when (resolution) {
            ConflictResolution.REPLACE -> direct
            ConflictResolution.KEEP_BOTH -> resolveUniqueName(destDir, desiredName)
            ConflictResolution.SKIP -> null
        }
    }

    fun buildBreadcrumbs(rootDir: File, currentDir: File): List<BreadcrumbSegment> {
        val rootCanonical = rootDir.canonicalFile
        val currentCanonical = currentDir.canonicalFile
        if (currentCanonical.path.startsWith(rootCanonical.path + File.separator) || currentCanonical.path == rootCanonical.path) {
            val segments = mutableListOf(
                BreadcrumbSegment(label = "Game Dir", path = rootCanonical.path)
            )
            if (currentCanonical.path != rootCanonical.path) {
                val relative = currentCanonical.path.removePrefix(rootCanonical.path + File.separator)
                var running = rootCanonical
                relative.split(File.separatorChar).filter { it.isNotEmpty() }.forEach { part ->
                    running = File(running, part)
                    segments.add(BreadcrumbSegment(label = part, path = running.path))
                }
            }
            return segments
        }

        // Outside rootDir (e.g., user jumped up): show filesystem segments
        val segments = mutableListOf<BreadcrumbSegment>()
        var running = File("/")
        segments.add(BreadcrumbSegment(label = "/", path = "/"))
        currentCanonical.path.split(File.separatorChar).filter { it.isNotEmpty() }.forEach { part ->
            running = File(running, part)
            segments.add(BreadcrumbSegment(label = part, path = running.path))
        }
        return segments
    }

    fun buildQuickShortcuts(rootDir: File): List<QuickShortcut> {
        val rootCanonical = rootDir.canonicalFile
        val list = mutableListOf(
            QuickShortcut(
                label = "Game Dir",
                relativePath = "",
                path = rootCanonical.path,
                exists = rootCanonical.exists()
            )
        )
        DEFAULT_SHORTCUT_FOLDERS.forEach { (label, rel) ->
            val dir = File(rootCanonical, rel)
            list.add(
                QuickShortcut(
                    label = label,
                    relativePath = rel,
                    path = dir.path,
                    exists = dir.exists() && dir.isDirectory
                )
            )
        }
        return list
    }

    suspend fun listDirectory(
        dir: File,
        showHidden: Boolean = false,
        sortBy: SortBy = SortBy.NAME,
        ascending: Boolean = true,
        query: String = ""
    ): Result<List<FileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!dir.exists() || !dir.isDirectory) {
                throw IOException("Directory does not exist: ${dir.path}")
            }
            val rawFiles = dir.listFiles() ?: emptyArray()
            val trimmedQuery = query.trim().lowercase(Locale.ROOT)

            val entries = rawFiles.asSequence()
                .filter { file -> showHidden || !file.name.startsWith(".") }
                .filter { file -> trimmedQuery.isEmpty() || file.name.lowercase(Locale.ROOT).contains(trimmedQuery) }
                .map { file ->
                    val isDir = file.isDirectory
                    val count = if (isDir) {
                        runCatching { file.list()?.size }.getOrNull()
                    } else null
                    FileEntry(
                        path = file.path,
                        name = file.name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else runCatching { file.length() }.getOrDefault(0L),
                        lastModified = runCatching { file.lastModified() }.getOrDefault(0L),
                        extension = if (isDir) "" else file.extension.lowercase(Locale.ROOT),
                        isHidden = file.name.startsWith("."),
                        itemCount = count
                    )
                }
                .toList()

            val comparator = when (sortBy) {
                SortBy.NAME -> compareBy<FileEntry> { it.name.lowercase(Locale.ROOT) }
                SortBy.SIZE -> compareBy<FileEntry> { it.sizeBytes }.thenBy { it.name.lowercase(Locale.ROOT) }
                SortBy.DATE -> compareBy<FileEntry> { it.lastModified }.thenBy { it.name.lowercase(Locale.ROOT) }
                SortBy.TYPE -> compareBy<FileEntry> { it.extension }.thenBy { it.name.lowercase(Locale.ROOT) }
            }

            val dirs = entries.filter { it.isDirectory }
            val files = entries.filter { !it.isDirectory }

            val sortedDirs = if (ascending) {
                when (sortBy) {
                    SortBy.DATE -> dirs.sortedWith(comparator)
                    else -> dirs.sortedBy { it.name.lowercase(Locale.ROOT) }
                }
            } else {
                when (sortBy) {
                    SortBy.DATE -> dirs.sortedWith(comparator.reversed())
                    else -> dirs.sortedByDescending { it.name.lowercase(Locale.ROOT) }
                }
            }

            val sortedFiles = if (ascending) files.sortedWith(comparator) else files.sortedWith(comparator.reversed())
            sortedDirs + sortedFiles
        }
    }

    suspend fun createFolder(parent: File, name: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val target = safeChild(parent, name)
            if (target.exists()) throw IOException("An item named '${target.name}' already exists")
            if (!target.mkdirs()) throw IOException("Failed to create folder '${target.name}'")
            target
        }
    }

    suspend fun createFile(parent: File, name: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val target = safeChild(parent, name)
            if (target.exists()) throw IOException("An item named '${target.name}' already exists")
            parent.mkdirs()
            if (!target.createNewFile()) throw IOException("Failed to create file '${target.name}'")
            target
        }
    }

    suspend fun rename(target: File, newName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val parent = target.parentFile ?: throw IOException("Cannot rename root directory")
            val destination = safeChild(parent, newName)
            if (destination.canonicalPath == target.canonicalPath) return@runCatching target
            if (destination.exists()) {
                throw IOException("An item named '${destination.name}' already exists")
            }
            if (!target.renameTo(destination)) {
                throw IOException("Failed to rename '${target.name}' to '${destination.name}'")
            }
            destination
        }
    }

    suspend fun deleteRecursive(
        targets: List<File>,
        onProgress: (FileOpProgress) -> Unit = {}
    ): BatchOpResult = withContext(Dispatchers.IO) {
        var deleted = 0
        val errors = mutableListOf<String>()
        val total = targets.size
        targets.forEachIndexed { index, file ->
            onProgress(FileOpProgress(index + 1, total, file.name))
            runCatching {
                if (!file.exists()) return@runCatching
                if (!file.deleteRecursively()) {
                    throw IOException("Could not delete '${file.name}'")
                }
                deleted++
            }.onFailure { e ->
                errors.add("${file.name}: ${e.message ?: "Delete failed"}")
            }
        }
        BatchOpResult(affectedCount = deleted, skippedCount = 0, errors = errors)
    }

    fun hasConflicts(sources: List<File>, destDir: File): List<String> {
        return sources.mapNotNull { src ->
            val candidate = File(destDir, src.name)
            if (candidate.exists() && candidate.canonicalPath != src.canonicalPath) src.name else null
        }
    }

    suspend fun copy(
        sources: List<File>,
        destDir: File,
        conflictResolution: ConflictResolution = ConflictResolution.KEEP_BOTH,
        onProgress: (FileOpProgress) -> Unit = {}
    ): BatchOpResult = withContext(Dispatchers.IO) {
        var copied = 0
        var skipped = 0
        val errors = mutableListOf<String>()
        destDir.mkdirs()

        sources.forEachIndexed { index, src ->
            onProgress(FileOpProgress(index + 1, sources.size, src.name))
            runCatching {
                if (!src.exists()) throw IOException("Source not found")
                if (src.isDirectory && isSameOrDescendant(src, destDir)) {
                    throw IOException("Cannot copy a folder into itself")
                }
                val target = resolveTargetFile(destDir, src.name, conflictResolution)
                if (target == null) {
                    skipped++
                    return@runCatching
                }
                if (target.canonicalPath == src.canonicalPath) {
                    val unique = resolveUniqueName(destDir, src.name)
                    copyEntry(src, unique)
                } else {
                    if (target.exists() && conflictResolution == ConflictResolution.REPLACE) {
                        target.deleteRecursively()
                    }
                    copyEntry(src, target)
                }
                copied++
            }.onFailure { e ->
                errors.add("${src.name}: ${e.message ?: "Copy failed"}")
            }
        }
        BatchOpResult(affectedCount = copied, skippedCount = skipped, errors = errors)
    }

    private fun copyEntry(src: File, dst: File) {
        if (src.isDirectory) {
            if (!dst.exists() && !dst.mkdirs()) {
                throw IOException("Failed to create folder '${dst.name}'")
            }
            src.listFiles()?.forEach { child ->
                copyEntry(child, File(dst, child.name))
            }
        } else {
            dst.parentFile?.mkdirs()
            src.inputStream().buffered().use { input ->
                dst.outputStream().buffered().use { output ->
                    input.copyTo(output)
                }
            }
        }
    }

    suspend fun move(
        sources: List<File>,
        destDir: File,
        conflictResolution: ConflictResolution = ConflictResolution.KEEP_BOTH,
        onProgress: (FileOpProgress) -> Unit = {}
    ): BatchOpResult = withContext(Dispatchers.IO) {
        var moved = 0
        var skipped = 0
        val errors = mutableListOf<String>()
        val records = mutableListOf<MoveRecord>()
        destDir.mkdirs()

        sources.forEachIndexed { index, src ->
            onProgress(FileOpProgress(index + 1, sources.size, src.name))
            runCatching {
                if (!src.exists()) throw IOException("Source not found")
                if (src.isDirectory && isSameOrDescendant(src, destDir)) {
                    throw IOException("Cannot move a folder into itself")
                }
                if (src.parentFile?.canonicalPath == destDir.canonicalPath) {
                    skipped++
                    return@runCatching
                }
                val target = resolveTargetFile(destDir, src.name, conflictResolution)
                if (target == null) {
                    skipped++
                    return@runCatching
                }
                if (target.exists() && conflictResolution == ConflictResolution.REPLACE) {
                    target.deleteRecursively()
                }
                val renamed = src.renameTo(target)
                if (!renamed) {
                    copyEntry(src, target)
                    if (!src.deleteRecursively()) {
                        throw IOException("Copied but could not remove original '${src.name}'")
                    }
                }
                records.add(MoveRecord(originalPath = src.path, movedPath = target.path))
                moved++
            }.onFailure { e ->
                errors.add("${src.name}: ${e.message ?: "Move failed"}")
            }
        }
        BatchOpResult(affectedCount = moved, skippedCount = skipped, errors = errors, moveRecords = records)
    }

    suspend fun compressToZip(
        sources: List<File>,
        destZip: File,
        onProgress: (FileOpProgress) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (sources.isEmpty()) throw IllegalArgumentException("No files selected to compress")
            destZip.parentFile?.mkdirs()
            val total = sources.size
            ZipOutputStream(BufferedOutputStream(FileOutputStream(destZip))).use { zos ->
                sources.forEachIndexed { index, src ->
                    onProgress(FileOpProgress(index + 1, total, src.name))
                    if (src.canonicalPath == destZip.canonicalPath) return@forEachIndexed
                    zipEntryRecursive(src, src.name, destZip.canonicalPath, zos)
                }
            }
            destZip
        }
    }

    private fun zipEntryRecursive(
        file: File,
        entryName: String,
        destZipCanonical: String,
        zos: ZipOutputStream
    ) {
        if (file.canonicalPath == destZipCanonical) return
        if (file.isDirectory) {
            val normalized = if (entryName.endsWith("/")) entryName else "$entryName/"
            val children = file.listFiles() ?: emptyArray()
            if (children.isEmpty()) {
                zos.putNextEntry(ZipEntry(normalized))
                zos.closeEntry()
            } else {
                children.forEach { child ->
                    zipEntryRecursive(child, "$normalized${child.name}", destZipCanonical, zos)
                }
            }
        } else {
            BufferedInputStream(FileInputStream(file)).use { bis ->
                zos.putNextEntry(ZipEntry(entryName))
                bis.copyTo(zos)
                zos.closeEntry()
            }
        }
    }

    suspend fun extractZip(
        archive: File,
        destDir: File,
        conflictResolution: ConflictResolution = ConflictResolution.REPLACE,
        onProgress: (FileOpProgress) -> Unit = {}
    ): Result<BatchOpResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (!archive.exists() || !archive.isFile) {
                throw IOException("Archive not found: ${archive.name}")
            }
            val destCanonical = destDir.canonicalFile
            if (!destCanonical.exists() && !destCanonical.mkdirs()) {
                throw IOException("Failed to create destination folder")
            }

            var extracted = 0
            var skipped = 0
            val errors = mutableListOf<String>()

            ZipInputStream(BufferedInputStream(FileInputStream(archive))).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    val entryName = entry.name
                    val outFile = File(destCanonical, entryName).canonicalFile
                    if (!outFile.path.startsWith(destCanonical.path + File.separator) && outFile.path != destCanonical.path) {
                        throw SecurityException("Zip-Slip blocked for entry: $entryName")
                    }

                    onProgress(FileOpProgress(extracted + skipped + 1, 0, outFile.name))

                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        val target = if (outFile.exists()) {
                            when (conflictResolution) {
                                ConflictResolution.REPLACE -> outFile
                                ConflictResolution.KEEP_BOTH -> resolveUniqueName(outFile.parentFile ?: destCanonical, outFile.name)
                                ConflictResolution.SKIP -> null
                            }
                        } else outFile

                        if (target == null) {
                            skipped++
                        } else {
                            BufferedOutputStream(FileOutputStream(target)).use { bos ->
                                zis.copyTo(bos)
                            }
                            extracted++
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            BatchOpResult(affectedCount = extracted, skippedCount = skipped, errors = errors)
        }
    }

    suspend fun copyStreamToDir(
        inputStream: InputStream,
        destDir: File,
        desiredName: String,
        conflictResolution: ConflictResolution = ConflictResolution.KEEP_BOTH
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            destDir.mkdirs()
            val sanitized = desiredName.replace('/', '_').replace('\\', '_').ifBlank { "imported_file" }
            val target = resolveTargetFile(destDir, sanitized, conflictResolution)
                ?: throw IOException("Skipped existing file '$sanitized'")
            BufferedOutputStream(FileOutputStream(target)).use { out ->
                inputStream.copyTo(out)
            }
            target
        }
    }

    suspend fun readTextSafe(
        file: File,
        maxBytes: Long = DEFAULT_MAX_TEXT_BYTES
    ): Result<FileTextContent> = withContext(Dispatchers.IO) {
        runCatching {
            if (!file.exists() || !file.isFile) throw IOException("File not found: ${file.name}")
            val totalBytes = file.length()
            if (totalBytes <= maxBytes) {
                FileTextContent(
                    text = file.readText(StandardCharsets.UTF_8),
                    truncated = false,
                    totalBytes = totalBytes
                )
            } else {
                // Safely tail the last maxBytes for huge log files
                val buffer = ByteArray(maxBytes.toInt())
                RandomAccessFile(file, "r").use { raf ->
                    raf.seek(totalBytes - maxBytes)
                    raf.readFully(buffer)
                }
                val raw = String(buffer, StandardCharsets.UTF_8)
                val firstNewline = raw.indexOf('\n')
                val clean = if (firstNewline in 0 until 1024) raw.substring(firstNewline + 1) else raw
                FileTextContent(
                    text = clean,
                    truncated = true,
                    totalBytes = totalBytes
                )
            }
        }
    }

    suspend fun writeText(file: File, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(content, StandardCharsets.UTF_8)
        }
    }

    suspend fun getProperties(file: File): Result<FileProperties> = withContext(Dispatchers.IO) {
        runCatching {
            if (!file.exists()) throw IOException("Item not found: ${file.name}")
            val isDir = file.isDirectory
            var totalSize = 0L
            var count = 0
            if (isDir) {
                val stack = ArrayDeque<File>()
                stack.add(file)
                var visited = 0
                val maxVisited = 20_000
                while (stack.isNotEmpty() && visited < maxVisited) {
                    val current = stack.removeLast()
                    val children = current.listFiles() ?: continue
                    for (child in children) {
                        visited++
                        if (child.isDirectory) {
                            stack.add(child)
                        } else {
                            totalSize += child.length()
                        }
                        if (current.path == file.path) {
                            count++
                        }
                    }
                }
            } else {
                totalSize = file.length()
                count = 1
            }

            FileProperties(
                path = file.canonicalPath,
                name = file.name,
                isDirectory = isDir,
                sizeBytes = totalSize,
                itemCount = count,
                lastModified = file.lastModified(),
                mimeType = guessMimeType(file),
                isReadable = file.canRead(),
                isWritable = file.canWrite(),
                isHidden = file.name.startsWith(".")
            )
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }
}
