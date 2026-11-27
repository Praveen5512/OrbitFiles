package com.orbitfiles.app.data.storage

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import androidx.exifinterface.media.ExifInterface
import com.orbitfiles.app.domain.engine.FileClassifier
import com.orbitfiles.app.domain.engine.LoopGuard
import com.orbitfiles.app.domain.model.FileCategory
import com.orbitfiles.app.domain.model.ScannedFile
import com.orbitfiles.app.domain.model.SourceFolderConfig
import com.orbitfiles.app.domain.model.TimestampSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.text.SimpleDateFormat
import java.util.Locale

class SafMetadataScanner(private val context: Context) {

    suspend fun scanSourceFolder(
        sourceConfig: SourceFolderConfig,
        activeDestinationUris: Set<String>
    ): List<ScannedFile> = withContext(Dispatchers.IO) {
        val rootUri = Uri.parse(sourceConfig.treeUri)
        val rootDoc = StorageUriHelper.fromDirectoryUri(context, rootUri) ?: return@withContext emptyList()
        if (!rootDoc.exists() || !rootDoc.isDirectory) return@withContext emptyList()

        val scanned = mutableListOf<ScannedFile>()
        val visitedDirs = mutableSetOf<String>()
        val rootId = StorageUriHelper.extractIdentifier(context, rootDoc.uri) ?: sourceConfig.treeUri
        visitedDirs.add(rootId)

        val queue = ArrayDeque<Pair<DocumentFile, String>>()
        queue.add(rootDoc to "")

        while (queue.isNotEmpty()) {
            val (dirDoc, prefix) = queue.removeFirst()
            val dirUriString = dirDoc.uri.toString()
            val children = runCatching { dirDoc.listFiles() }.getOrDefault(emptyArray())

            for (child in children) {
                val name = child.name ?: continue
                val relativePath = if (prefix.isEmpty()) name else "$prefix/$name"
                if (child.isDirectory) {
                    if (!sourceConfig.scanRecursively) continue
                    val localFile = StorageUriHelper.toLocalFile(child.uri)
                    if (localFile != null && isRestrictedSystemFolder(localFile.absolutePath)) continue

                    val childUriStr = child.uri.toString()
                    val docId = StorageUriHelper.extractIdentifier(context, child.uri)
                    val shouldSkip = LoopGuard.shouldSkipDirectory(
                        candidateUri = childUriStr,
                        candidateIdentifier = docId,
                        activeDestinationUris = activeDestinationUris,
                        visitedIdentifiers = visitedDirs
                    )
                    if (!shouldSkip) {
                        queue.add(child to relativePath)
                    }
                } else if (child.isFile) {
                    scanned += extractMetadata(
                        fileDoc = child,
                        parentUriString = dirUriString,
                        relativePath = relativePath,
                        name = name
                    )
                }
            }
        }
        scanned
    }

    private fun isRestrictedSystemFolder(path: String): Boolean {
        val normalized = path.replace('\\', '/').lowercase()
        return normalized.endsWith("/android/data") ||
            normalized.contains("/android/data/") ||
            normalized.endsWith("/android/obb") ||
            normalized.contains("/android/obb/")
    }

    private fun extractMetadata(
        fileDoc: DocumentFile,
        parentUriString: String,
        relativePath: String,
        name: String
    ): ScannedFile {
        val ext = FileClassifier.extractExtension(name)
        val mime = fileDoc.type
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.substringAfterLast('.'))
            ?: "application/octet-stream"
        val category = FileClassifier.classifyCategory(name, mime)
        val sizeBytes = fileDoc.length().coerceAtLeast(0L)
        val lastModified = fileDoc.lastModified().coerceAtLeast(0L)
        val docId = StorageUriHelper.extractIdentifier(context, fileDoc.uri) ?: fileDoc.uri.toString()

        val (createdMillis, tsSource) = resolveCreatedTimestamp(
            uri = fileDoc.uri,
            category = category,
            ext = ext,
            lastModified = lastModified
        )

        val activeWrite = FileClassifier.isProbablyActiveWrite(
            fileName = name,
            sizeBytes = sizeBytes,
            lastModifiedMillis = lastModified
        )

        return ScannedFile(
            uriString = fileDoc.uri.toString(),
            parentUriString = parentUriString,
            documentId = docId,
            relativePath = relativePath,
            name = name,
            extension = ext,
            mimeType = mime,
            category = category,
            sizeBytes = sizeBytes,
            createdTimestampMillis = createdMillis,
            timestampSource = tsSource,
            lastModifiedMillis = lastModified,
            isProbablyBeingWritten = activeWrite
        )
    }

    private fun resolveCreatedTimestamp(
        uri: Uri,
        category: FileCategory,
        ext: String,
        lastModified: Long
    ): Pair<Long, TimestampSource> {
        if (category == FileCategory.IMAGES && ext in setOf("jpg", "jpeg", "heic", "heif", "dng", "webp")) {
            val exifMillis = readExifDateMillis(uri)
            if (exifMillis != null && exifMillis > 0L) {
                return exifMillis to TimestampSource.EXIF
            }
        }
        val localFile = StorageUriHelper.toLocalFile(uri)
        if (localFile != null) {
            val fsCreated = runCatching {
                Files.readAttributes(localFile.toPath(), BasicFileAttributes::class.java)
                    .creationTime()
                    .toMillis()
            }.getOrNull()
            if (fsCreated != null && fsCreated > 0L) {
                return fsCreated to TimestampSource.FILESYSTEM_CREATED
            }
        }
        return lastModified to TimestampSource.LAST_MODIFIED
    }

    private fun readExifDateMillis(uri: Uri): Long? {
        return runCatching {
            StorageUriHelper.openInputStream(context, uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val raw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                    ?: return@use null
                SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(raw)?.time
            }
        }.getOrNull()
    }

    companion object {
        fun formatTreeUriDisplayName(context: Context, treeUri: Uri): String =
            StorageUriHelper.formatDisplayName(context, treeUri)

        fun formatTreeUriDisplayPath(context: Context, treeUri: Uri): String =
            StorageUriHelper.formatDisplayPath(context, treeUri)
    }
}
