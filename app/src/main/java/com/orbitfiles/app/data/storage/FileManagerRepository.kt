package com.orbitfiles.app.data.storage

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.orbitfiles.app.domain.engine.ConflictNameResolver
import com.orbitfiles.app.domain.engine.FileClassifier
import com.orbitfiles.app.domain.engine.FileVisibilityPolicy
import com.orbitfiles.app.domain.model.FileCategory
import com.orbitfiles.app.domain.model.FileItem
import com.orbitfiles.app.domain.model.FileSortField
import com.orbitfiles.app.domain.model.QuickBucket
import com.orbitfiles.app.domain.model.SortOrder
import com.orbitfiles.app.domain.model.StorageVolumeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest

class FileManagerRepository(private val context: Context) {

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    suspend fun getStorageVolumes(): List<StorageVolumeInfo> = withContext(Dispatchers.IO) {
        val result = mutableListOf<StorageVolumeInfo>()
        val seenRoots = mutableSetOf<String>()

        val primaryDir = Environment.getExternalStorageDirectory()
        if (primaryDir != null && primaryDir.exists()) {
            seenRoots += primaryDir.absolutePath
            result += buildVolumeInfo(
                id = "primary",
                label = "Internal Storage",
                root = primaryDir,
                isRemovable = false
            )
        }

        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && storageManager != null) {
            storageManager.storageVolumes.forEachIndexed { idx, vol ->
                val dir = vol.directory
                if (dir != null && dir.exists() && seenRoots.add(dir.absolutePath)) {
                    val label = vol.getDescription(context)?.takeIf { it.isNotBlank() } ?: "SD Card"
                    result += buildVolumeInfo(
                        id = "vol_$idx",
                        label = label,
                        root = dir,
                        isRemovable = vol.isRemovable
                    )
                }
            }
        } else {
            // Fallback for API 26-29: infer volume roots from getExternalFilesDirs
            context.getExternalFilesDirs(null).filterNotNull().forEachIndexed { idx, appDir ->
                val path = appDir.absolutePath
                val marker = "/Android/data/"
                val rootPath = if (path.contains(marker)) path.substringBefore(marker) else null
                val rootFile = rootPath?.let(::File)
                if (rootFile != null && rootFile.exists() && seenRoots.add(rootFile.absolutePath)) {
                    result += buildVolumeInfo(
                        id = "ext_$idx",
                        label = "SD Storage",
                        root = rootFile,
                        isRemovable = true
                    )
                }
            }
        }
        result
    }

    private fun buildVolumeInfo(
        id: String,
        label: String,
        root: File,
        isRemovable: Boolean
    ): StorageVolumeInfo {
        val stat = StatFs(root.absolutePath)
        val total = stat.totalBytes
        val free = stat.availableBytes
        val used = (total - free).coerceAtLeast(0L)

        // Lightweight top-level & standard directories breakdown (bounded scan)
        val categoryCounts = mutableMapOf<FileCategory, Int>()
        val categoryBytes = mutableMapOf<FileCategory, Long>()
        var sampledFiles = 0
        val maxSample = 1500
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty() && sampledFiles < maxSample) {
            val dir = stack.removeFirst()
            if (isProtectedOrHidden(dir) && dir.absolutePath != root.absolutePath) continue
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (sampledFiles >= maxSample) break
                if (isProtectedOrHidden(child)) continue
                if (child.isDirectory) {
                    if (!Files.isSymbolicLink(child.toPath())) {
                        stack.add(child)
                    }
                } else {
                    sampledFiles++
                    val cat = FileClassifier.classifyCategory(child.name)
                    categoryCounts[cat] = (categoryCounts[cat] ?: 0) + 1
                    categoryBytes[cat] = (categoryBytes[cat] ?: 0L) + child.length()
                }
            }
        }

        val mediaBytes = (categoryBytes[FileCategory.IMAGES] ?: 0L) +
            (categoryBytes[FileCategory.VIDEOS] ?: 0L) +
            (categoryBytes[FileCategory.AUDIO] ?: 0L)
        val docsAndOtherBytes = (categoryBytes[FileCategory.DOCUMENTS_PDF] ?: 0L) +
            (categoryBytes[FileCategory.ARCHIVES] ?: 0L) +
            (categoryBytes[FileCategory.APKS] ?: 0L) +
            (categoryBytes[FileCategory.OTHER] ?: 0L)
        val remainingUsed = (used - mediaBytes - docsAndOtherBytes).coerceAtLeast(0L)
        val appsBytes = (remainingUsed * 0.55).toLong()
        val systemBytes = (remainingUsed - appsBytes).coerceAtLeast(0L)

        return StorageVolumeInfo(
            id = id,
            label = label,
            rootPath = root.absolutePath,
            totalBytes = total,
            usedBytes = used,
            freeBytes = free,
            isRemovable = isRemovable,
            mediaBytes = mediaBytes,
            appsBytes = appsBytes + docsAndOtherBytes,
            systemBytes = systemBytes,
            categoryCounts = categoryCounts,
            categoryBytes = categoryBytes
        )
    }

    suspend fun listDirectory(
        directoryPath: String,
        sortField: FileSortField = FileSortField.NAME,
        sortOrder: SortOrder = SortOrder.ASCENDING
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val dir = File(directoryPath)
        if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()
        if (isProtectedOrHidden(dir)) {
            return@withContext emptyList()
        }
        val children = dir.listFiles()?.filterNot { isProtectedOrHidden(it) }.orEmpty()
        val items = children.map { fileToItem(it) }
        sortItems(items, sortField, sortOrder)
    }

    suspend fun loadQuickBucket(
        rootPath: String,
        bucket: QuickBucket,
        sortField: FileSortField = FileSortField.DATE,
        sortOrder: SortOrder = SortOrder.DESCENDING
    ): List<FileItem> = withContext(Dispatchers.IO) {
        if (bucket == QuickBucket.DOWNLOADS) {
            val downloads = File(rootPath, "Download")
            val altDownloads = File(rootPath, "Downloads")
            val target = when {
                downloads.exists() -> downloads
                altDownloads.exists() -> altDownloads
                else -> File(rootPath)
            }
            return@withContext listDirectory(target.absolutePath, sortField, sortOrder)
        }

        val collected = mutableListOf<FileItem>()
        val stack = ArrayDeque<File>()
        stack.add(File(rootPath))
        val visited = mutableSetOf<String>()
        val maxResults = 400
        val maxScannedDirs = 350
        var scannedDirs = 0

        while (stack.isNotEmpty() && scannedDirs < maxScannedDirs && collected.size < maxResults) {
            val current = stack.removeFirst()
            val canonical = runCatching { current.canonicalPath }.getOrDefault(current.absolutePath)
            if (!visited.add(canonical)) continue
            if (isProtectedOrHidden(current) && current.absolutePath != rootPath) continue

            scannedDirs++
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (collected.size >= maxResults) break
                if (isProtectedOrHidden(child)) continue
                if (child.isDirectory) {
                    if (!Files.isSymbolicLink(child.toPath())) {
                        stack.add(child)
                    }
                } else {
                    val item = fileToItem(child)
                    val matches = when (bucket) {
                        QuickBucket.RECENT -> true
                        QuickBucket.IMAGES -> item.category == FileCategory.IMAGES
                        QuickBucket.DOCUMENTS -> item.category == FileCategory.DOCUMENTS_PDF
                        QuickBucket.VIDEOS -> item.category == FileCategory.VIDEOS
                        QuickBucket.AUDIO -> item.category == FileCategory.AUDIO
                        QuickBucket.APKS -> item.category == FileCategory.APKS
                        QuickBucket.ARCHIVES -> item.category == FileCategory.ARCHIVES
                        QuickBucket.DOWNLOADS -> true
                    }
                    if (matches) {
                        collected += item
                    }
                }
            }
        }
        sortItems(collected, sortField, sortOrder)
    }

    suspend fun searchInDirectory(
        directoryPath: String,
        query: String,
        sortField: FileSortField = FileSortField.NAME,
        sortOrder: SortOrder = SortOrder.ASCENDING
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext listDirectory(directoryPath, sortField, sortOrder)

        val root = File(directoryPath)
        if (!root.exists() || !root.isDirectory || isProtectedOrHidden(root)) return@withContext emptyList()

        val results = mutableListOf<FileItem>()
        val stack = ArrayDeque<File>()
        stack.add(root)
        val visited = mutableSetOf<String>()
        val maxResults = 300

        while (stack.isNotEmpty() && results.size < maxResults) {
            val dir = stack.removeFirst()
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (!visited.add(canonical)) continue
            if (isProtectedOrHidden(dir) && dir.absolutePath != directoryPath) continue

            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (results.size >= maxResults) break
                if (isProtectedOrHidden(child)) continue
                if (child.name.contains(trimmed, ignoreCase = true)) {
                    results += fileToItem(child)
                }
                if (child.isDirectory && !Files.isSymbolicLink(child.toPath())) {
                    stack.add(child)
                }
            }
        }
        sortItems(results, sortField, sortOrder)
    }

    suspend fun countFilesInDownloads(rootPath: String): Int = withContext(Dispatchers.IO) {
        val dl = File(rootPath, "Download").takeIf { it.exists() }
            ?: File(rootPath, "Downloads").takeIf { it.exists() }
            ?: return@withContext 0
        dl.listFiles()?.count { it.isFile && !isProtectedOrHidden(it) } ?: 0
    }

    suspend fun createFolder(parentPath: String, folderName: String): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = folderName.trim()
            require(cleanName.isNotEmpty()) { "Folder name cannot be empty" }
            val parent = File(parentPath)
            val existing = parent.list()?.toSet().orEmpty()
            val finalName = ConflictNameResolver.resolveNonCollidingName(cleanName, existing)
            val created = File(parent, finalName)
            check(created.mkdirs()) { "Unable to create folder (check permissions)" }
            fileToItem(created)
        }
    }

    suspend fun renameFile(path: String, newName: String): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = newName.trim()
            require(clean.isNotEmpty()) { "Name cannot be empty" }
            val source = File(path)
            require(source.exists()) { "File no longer exists" }
            val target = File(source.parentFile, clean)
            require(!target.exists()) { "A file named \"$clean\" already exists" }
            check(source.renameTo(target)) { "Rename failed (check storage permissions)" }
            fileToItem(target)
        }
    }

    suspend fun deleteFiles(paths: List<String>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            for (path in paths) {
                val file = File(path)
                if (!file.exists()) continue
                val deleted = if (file.isDirectory) file.deleteRecursively() else file.delete()
                if (deleted) count++
            }
            count
        }
    }

    suspend fun copyFiles(paths: List<String>, targetDirPath: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val targetDir = File(targetDirPath)
            require(targetDir.exists() && targetDir.isDirectory) { "Target folder unavailable" }
            var copied = 0
            for (path in paths) {
                val src = File(path)
                if (!src.exists()) continue
                val existing = targetDir.list()?.toSet().orEmpty()
                val destName = ConflictNameResolver.resolveNonCollidingName(src.name, existing)
                val dest = File(targetDir, destName)
                if (src.isDirectory) {
                    copyDirectoryRecursive(src, dest)
                    copied++
                } else {
                    copyFileVerified(src, dest)
                    copied++
                }
            }
            copied
        }
    }

    suspend fun moveFiles(paths: List<String>, targetDirPath: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val targetDir = File(targetDirPath)
            require(targetDir.exists() && targetDir.isDirectory) { "Target folder unavailable" }
            var moved = 0
            for (path in paths) {
                val src = File(path)
                if (!src.exists()) continue
                val existing = targetDir.list()?.toSet().orEmpty()
                val destName = ConflictNameResolver.resolveNonCollidingName(src.name, existing)
                val dest = File(targetDir, destName)
                if (src.renameTo(dest)) {
                    moved++
                } else if (src.isDirectory) {
                    copyDirectoryRecursive(src, dest)
                    check(src.deleteRecursively()) { "Copied directory but could not remove source" }
                    moved++
                } else {
                    copyFileVerified(src, dest)
                    check(src.delete()) { "Verified destination copy but could not delete source" }
                    moved++
                }
            }
            moved
        }
    }

    fun buildOpenIntent(item: FileItem): Intent {
        val file = File(item.path)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, item.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildShareIntent(items: List<FileItem>): Intent {
        val files = items.filter { !it.isDirectory }.map { File(it.path) }
        return if (files.size <= 1) {
            val file = files.firstOrNull()
            val uri = file?.let { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it) }
            Intent(Intent.ACTION_SEND).apply {
                type = items.firstOrNull()?.mimeType?.ifBlank { "*/*" } ?: "*/*"
                if (uri != null) putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val uris = ArrayList(
                files.map { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it) }
            )
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    fun isRestrictedAndroidPath(path: String): Boolean {
        return FileVisibilityPolicy.isAndroidSystemFolder(path)
    }

    fun isProtectedOrHidden(file: File): Boolean {
        return FileVisibilityPolicy.isHiddenOrProtected(file.absolutePath, file.name)
    }

    fun isProtectedOrHiddenPath(path: String): Boolean {
        return FileVisibilityPolicy.isHiddenOrProtected(path)
    }

    private fun fileToItem(file: File): FileItem {
        val path = file.absolutePath
        val isDir = file.isDirectory
        val isSymlink = runCatching { Files.isSymbolicLink(file.toPath()) }.getOrDefault(false)
        val isRestricted = isRestrictedAndroidPath(path) || !file.canRead()
        val ext = if (isDir) "" else FileClassifier.extractExtension(file.name)
        val mime = if (isDir) {
            "vnd.android.document/directory"
        } else {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.substringAfterLast('.'))
                ?: "application/octet-stream"
        }
        val category = if (isDir) FileCategory.OTHER else FileClassifier.classifyCategory(file.name, mime)
        val lastModified = file.lastModified()
        val created = runCatching {
            Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
                .creationTime()
                .toMillis()
                .takeIf { it > 0L } ?: lastModified
        }.getOrDefault(lastModified)
        val childCount = if (isDir && !isRestricted) {
            file.list()?.count { childName ->
                !FileVisibilityPolicy.isHiddenOrProtected("$path/$childName", childName)
            }
        } else null

        return FileItem(
            path = path,
            uriString = file.toURI().toString(),
            name = file.name,
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else file.length(),
            lastModifiedMillis = lastModified,
            createdMillis = created,
            mimeType = mime,
            extension = ext,
            category = category,
            isRestricted = isRestricted,
            isSymlink = isSymlink,
            childCount = childCount
        )
    }

    private fun sortItems(
        items: List<FileItem>,
        field: FileSortField,
        order: SortOrder
    ): List<FileItem> {
        val comparator = Comparator<FileItem> { a, b ->
            // Folders always precede files
            if (a.isDirectory != b.isDirectory) {
                return@Comparator if (a.isDirectory) -1 else 1
            }
            val cmp = when (field) {
                FileSortField.NAME -> a.sortKey.compareTo(b.sortKey)
                FileSortField.DATE -> a.lastModifiedMillis.compareTo(b.lastModifiedMillis)
                FileSortField.SIZE -> a.sizeBytes.compareTo(b.sizeBytes)
                FileSortField.TYPE -> a.extension.compareTo(b.extension).let {
                    if (it == 0) a.sortKey.compareTo(b.sortKey) else it
                }
            }
            if (order == SortOrder.ASCENDING) cmp else -cmp
        }
        return items.sortedWith(comparator)
    }

    private fun copyDirectoryRecursive(src: File, dest: File) {
        if (!dest.exists()) dest.mkdirs()
        val children = src.listFiles() ?: return
        for (child in children) {
            val childDest = File(dest, child.name)
            if (child.isDirectory) {
                if (!Files.isSymbolicLink(child.toPath())) {
                    copyDirectoryRecursive(child, childDest)
                }
            } else {
                copyFileVerified(child, childDest)
            }
        }
    }

    private fun copyFileVerified(src: File, dest: File) {
        val expectedSize = src.length()
        val srcHash = computeSha256(src)
        FileInputStream(src).use { input ->
            FileOutputStream(dest).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
                output.fd.sync()
            }
        }
        if (!dest.exists() || dest.length() != expectedSize || computeSha256(dest) != srcHash) {
            dest.delete()
            error("Atomic verification failed for ${src.name}")
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
