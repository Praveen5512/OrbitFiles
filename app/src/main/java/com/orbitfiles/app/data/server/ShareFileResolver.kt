package com.orbitfiles.app.data.server

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.orbitfiles.app.data.storage.StorageUriHelper
import com.orbitfiles.app.domain.engine.FileClassifier
import com.orbitfiles.app.domain.engine.PathSanitizer
import com.orbitfiles.app.domain.model.FileCategory
import com.orbitfiles.app.domain.model.SharedFolder
import java.io.Closeable
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.InputStream
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

data class ServerFileEntry(
    val id: String,
    val shareId: String,
    val shareName: String = "",
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val mimeType: String,
    val relativePath: String
) {
    val streamUrl: String
        get() = "/api/shares/${urlEncode(shareId)}/files/${urlEncode(id)}/stream"

    val downloadUrl: String
        get() = "/api/shares/${urlEncode(shareId)}/files/${urlEncode(id)}/download"

    companion object {
        fun urlEncode(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}

interface SeekableFileHandle : Closeable {
    val name: String
    val mimeType: String
    val sizeBytes: Long
    fun streamRange(start: Long, endInclusive: Long, onChunk: (ByteArray, Int) -> Unit)
}

data class ResolvedFileInfo(
    val name: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val channel: FileChannel,
    val fileDescriptor: FileDescriptor?,
    private val onClose: () -> Unit
) : Closeable {
    override fun close() = onClose()
}

interface FileShareDataSource {
    fun getShares(): List<SharedFolder>
    fun isShareAccessible(share: SharedFolder): Boolean
    fun listDirectory(shareId: String, relativePath: String): List<ServerFileEntry>?
    fun aggregateMedia(typeFilter: String): List<ServerFileEntry>
    fun openSeekableFile(shareId: String, relativePath: String): SeekableFileHandle?
}

class AndroidShareDataSource(
    private val context: Context,
    private val sharesProvider: () -> List<SharedFolder>
) : FileShareDataSource {

    override fun getShares(): List<SharedFolder> = sharesProvider()

    override fun isShareAccessible(share: SharedFolder): Boolean {
        val doc = StorageUriHelper.fromDirectoryUri(context, Uri.parse(share.uriString))
        return doc != null && doc.exists() && doc.isDirectory
    }

    override fun listDirectory(shareId: String, relativePath: String): List<ServerFileEntry>? {
        val cleanPath = PathSanitizer.sanitizeRelativePath(relativePath) ?: return null
        val share = getShares().firstOrNull { it.id == shareId } ?: return null
        val rootDoc = StorageUriHelper.fromDirectoryUri(context, Uri.parse(share.uriString)) ?: return null
        val targetDoc = if (cleanPath.isEmpty()) rootDoc else navigateDoc(rootDoc, cleanPath) ?: return null
        if (!targetDoc.exists() || !targetDoc.isDirectory) return null

        val children = runCatching { targetDoc.listFiles() }.getOrDefault(emptyArray())
        return children.mapNotNull { child ->
            val name = child.name ?: return@mapNotNull null
            val childRel = if (cleanPath.isEmpty()) name else "$cleanPath/$name"
            val isDir = child.isDirectory
            val mime = if (isDir) {
                "inode/directory"
            } else {
                resolveMimeType(name, child.type)
            }
            ServerFileEntry(
                id = childRel,
                shareId = shareId,
                shareName = share.name,
                name = name,
                isDirectory = isDir,
                size = if (isDir) 0L else child.length().coerceAtLeast(0L),
                lastModified = child.lastModified().coerceAtLeast(0L),
                mimeType = mime,
                relativePath = childRel
            )
        }.sortedWith(compareBy<ServerFileEntry> { !it.isDirectory }.thenBy { it.name.lowercase() })
    }

    override fun aggregateMedia(typeFilter: String): List<ServerFileEntry> {
        val normalized = typeFilter.lowercase()
        val results = mutableListOf<ServerFileEntry>()
        val maxItems = 400
        for (share in getShares()) {
            if (results.size >= maxItems) break
            val rootDoc = StorageUriHelper.fromDirectoryUri(context, Uri.parse(share.uriString)) ?: continue
            val queue = ArrayDeque<Pair<DocumentFile, String>>()
            queue.add(rootDoc to "")
            var visitedDirs = 0
            while (queue.isNotEmpty() && visitedDirs < 150 && results.size < maxItems) {
                val (dir, prefix) = queue.removeFirst()
                visitedDirs++
                val children = runCatching { dir.listFiles() }.getOrDefault(emptyArray())
                for (child in children) {
                    if (results.size >= maxItems) break
                    val name = child.name ?: continue
                    val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                    if (child.isDirectory) {
                        if (!name.startsWith(".")) queue.add(child to rel)
                    } else if (child.isFile) {
                        val mime = resolveMimeType(name, child.type)
                        val category = FileClassifier.classifyCategory(name, mime)
                        val matches = when (normalized) {
                            "video", "videos" -> category == FileCategory.VIDEOS
                            "audio", "music" -> category == FileCategory.AUDIO
                            "image", "images", "photo", "photos" -> category == FileCategory.IMAGES
                            else -> category in setOf(FileCategory.VIDEOS, FileCategory.AUDIO, FileCategory.IMAGES)
                        }
                        if (matches) {
                            results += ServerFileEntry(
                                id = rel,
                                shareId = share.id,
                                shareName = share.name,
                                name = name,
                                isDirectory = false,
                                size = child.length().coerceAtLeast(0L),
                                lastModified = child.lastModified().coerceAtLeast(0L),
                                mimeType = mime,
                                relativePath = rel
                            )
                        }
                    }
                }
            }
        }
        return results
    }

    override fun openSeekableFile(shareId: String, relativePath: String): SeekableFileHandle? {
        val cleanPath = PathSanitizer.sanitizeRelativePath(relativePath) ?: return null
        if (cleanPath.isEmpty()) return null
        val share = getShares().firstOrNull { it.id == shareId } ?: return null
        val rootDoc = StorageUriHelper.fromDirectoryUri(context, Uri.parse(share.uriString)) ?: return null
        val fileDoc = navigateDoc(rootDoc, cleanPath) ?: return null
        if (!fileDoc.exists() || !fileDoc.isFile) return null

        val name = fileDoc.name ?: cleanPath.substringAfterLast('/')
        val mime = resolveMimeType(name, fileDoc.type)
        val size = fileDoc.length().coerceAtLeast(0L)

        // O(1) FileChannel seeking for both file:// and SAF content:// via ParcelFileDescriptor
        val localFile = StorageUriHelper.toLocalFile(fileDoc.uri)
        if (localFile != null) {
            val fis = runCatching { FileInputStream(localFile) }.getOrNull() ?: return null
            return FileChannelHandle(name, mime, localFile.length(), fis, fis.channel, null)
        }

        val pfd = runCatching { context.contentResolver.openFileDescriptor(fileDoc.uri, "r") }.getOrNull()
        if (pfd != null) {
            val fis = runCatching { FileInputStream(pfd.fileDescriptor) }.getOrNull()
            if (fis != null) {
                val statSize = pfd.statSize.takeIf { it >= 0L } ?: size
                return FileChannelHandle(name, mime, statSize, fis, fis.channel, pfd)
            }
            runCatching { pfd.close() }
        }

        val stream = runCatching { StorageUriHelper.openInputStream(context, fileDoc.uri) }.getOrNull()
            ?: return null
        return FallbackStreamHandle(name, mime, size, stream)
    }

    fun openFileChannel(shareId: String, relativePath: String): ResolvedFileInfo? {
        val cleanPath = PathSanitizer.sanitizeRelativePath(relativePath) ?: return null
        if (cleanPath.isEmpty()) return null
        val share = getShares().firstOrNull { it.id == shareId } ?: return null
        val rootDoc = StorageUriHelper.fromDirectoryUri(context, Uri.parse(share.uriString)) ?: return null
        val fileDoc = navigateDoc(rootDoc, cleanPath) ?: return null
        if (!fileDoc.exists() || !fileDoc.isFile) return null

        val name = fileDoc.name ?: cleanPath.substringAfterLast('/')
        val lastMod = fileDoc.lastModified().coerceAtLeast(0L)

        val localFile = StorageUriHelper.toLocalFile(fileDoc.uri)
        if (localFile != null) {
            val fis = runCatching { FileInputStream(localFile) }.getOrNull() ?: return null
            return ResolvedFileInfo(
                name = name,
                sizeBytes = localFile.length(),
                lastModified = localFile.lastModified().coerceAtLeast(lastMod),
                channel = fis.channel,
                fileDescriptor = runCatching { fis.fd }.getOrNull(),
                onClose = {
                    runCatching { fis.channel.close() }
                    runCatching { fis.close() }
                }
            )
        }

        val pfd = runCatching { context.contentResolver.openFileDescriptor(fileDoc.uri, "r") }.getOrNull()
            ?: return null
        val fis = runCatching { FileInputStream(pfd.fileDescriptor) }.getOrNull()
        if (fis == null) {
            runCatching { pfd.close() }
            return null
        }
        val statSize = pfd.statSize.takeIf { it >= 0L } ?: fileDoc.length().coerceAtLeast(0L)
        return ResolvedFileInfo(
            name = name,
            sizeBytes = statSize,
            lastModified = lastMod,
            channel = fis.channel,
            fileDescriptor = pfd.fileDescriptor,
            onClose = {
                runCatching { fis.channel.close() }
                runCatching { fis.close() }
                runCatching { pfd.close() }
            }
        )
    }

    private fun navigateDoc(rootDoc: DocumentFile, cleanRelativePath: String): DocumentFile? {
        var current: DocumentFile = rootDoc
        for (segment in cleanRelativePath.split('/')) {
            val next = current.findFile(segment) ?: return null
            current = next
        }
        return current
    }

    private fun resolveMimeType(fileName: String, docType: String?): String {
        if (!docType.isNullOrBlank() && docType != "application/octet-stream") return docType
        val ext = FileClassifier.extractExtension(fileName).substringAfterLast('.')
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}

private class FileChannelHandle(
    override val name: String,
    override val mimeType: String,
    override val sizeBytes: Long,
    private val fis: FileInputStream,
    private val channel: FileChannel,
    private val pfd: ParcelFileDescriptor?
) : SeekableFileHandle {

    override fun streamRange(start: Long, endInclusive: Long, onChunk: (ByteArray, Int) -> Unit) {
        val raw = ByteArray(64 * 1024)
        val buf = ByteBuffer.wrap(raw)

        val positioned = runCatching {
            channel.position(start)
            true
        }.getOrDefault(false)

        if (!positioned && start > 0L) {
            var remainingSkip = start
            while (remainingSkip > 0L) {
                val toSkip = remainingSkip.coerceAtMost(raw.size.toLong()).toInt()
                val skippedRead = fis.read(raw, 0, toSkip)
                if (skippedRead <= 0) return
                remainingSkip -= skippedRead.toLong()
            }
        }

        var remaining = (endInclusive - start + 1L).coerceAtLeast(0L)
        while (remaining > 0L) {
            buf.clear()
            val toRead = remaining.coerceAtMost(raw.size.toLong()).toInt()
            buf.limit(toRead)
            val read = channel.read(buf)
            if (read <= 0) break
            onChunk(raw, read)
            remaining -= read.toLong()
        }
    }

    override fun close() {
        runCatching { channel.close() }
        runCatching { fis.close() }
        runCatching { pfd?.close() }
    }
}

private class FallbackStreamHandle(
    override val name: String,
    override val mimeType: String,
    override val sizeBytes: Long,
    private val input: InputStream
) : SeekableFileHandle {

    override fun streamRange(start: Long, endInclusive: Long, onChunk: (ByteArray, Int) -> Unit) {
        var skipped = 0L
        while (skipped < start) {
            val s = input.skip(start - skipped)
            if (s <= 0) {
                if (input.read() < 0) return
                skipped++
            } else {
                skipped += s
            }
        }
        var remaining = (endInclusive - start + 1L).coerceAtLeast(0L)
        val raw = ByteArray(64 * 1024)
        while (remaining > 0L) {
            val toRead = remaining.coerceAtMost(raw.size.toLong()).toInt()
            val read = input.read(raw, 0, toRead)
            if (read <= 0) break
            onChunk(raw, read)
            remaining -= read.toLong()
        }
    }

    override fun close() {
        runCatching { input.close() }
    }
}
