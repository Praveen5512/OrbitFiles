package com.orbitfiles.app.data.storage

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

object StorageUriHelper {

    fun isFileUri(uri: Uri): Boolean = uri.scheme.equals("file", ignoreCase = true)

    fun toLocalFile(uri: Uri): File? {
        if (!isFileUri(uri)) return null
        val path = uri.path ?: return null
        return File(path)
    }

    fun fromDirectoryUri(context: Context, uri: Uri): DocumentFile? {
        return if (isFileUri(uri)) {
            toLocalFile(uri)?.let { DocumentFile.fromFile(it) }
        } else {
            DocumentFile.fromTreeUri(context, uri)
        }
    }

    fun fromSingleFileUri(context: Context, uri: Uri): DocumentFile? {
        return if (isFileUri(uri)) {
            toLocalFile(uri)?.let { DocumentFile.fromFile(it) }
        } else {
            DocumentFile.fromSingleUri(context, uri)
        }
    }

    fun openInputStream(context: Context, uri: Uri): InputStream? {
        return if (isFileUri(uri)) {
            val file = toLocalFile(uri) ?: return null
            FileInputStream(file)
        } else {
            context.contentResolver.openInputStream(uri)
        }
    }

    fun openOutputStream(context: Context, uri: Uri): OutputStream? {
        return if (isFileUri(uri)) {
            val file = toLocalFile(uri) ?: return null
            FileOutputStream(file, false)
        } else {
            context.contentResolver.openOutputStream(uri, "wt")
        }
    }

    /**
     * Creates a new file inside [dirDoc]. For `file://` URIs we create the `File` directly
     * instead of calling `RawDocumentFile.createFile("application/octet-stream", name)`
     * which would otherwise append `.bin`.
     */
    fun createFileInDirectory(
        dirDoc: DocumentFile,
        dirUri: Uri,
        fileName: String
    ): DocumentFile? {
        if (isFileUri(dirUri)) {
            val dirFile = toLocalFile(dirUri) ?: return null
            if (!dirFile.exists()) dirFile.mkdirs()
            val target = File(dirFile, fileName)
            if (target.exists()) return null
            if (!target.createNewFile()) return null
            return DocumentFile.fromFile(target)
        }
        return dirDoc.createFile("application/octet-stream", fileName)
    }

    fun renameDocument(doc: DocumentFile, finalName: String): DocumentFile? {
        if (isFileUri(doc.uri)) {
            val srcFile = toLocalFile(doc.uri) ?: return null
            val targetFile = File(srcFile.parentFile, finalName)
            if (!srcFile.renameTo(targetFile)) return null
            return DocumentFile.fromFile(targetFile)
        }
        return if (doc.renameTo(finalName)) doc else null
    }

    fun extractIdentifier(context: Context, uri: Uri): String? {
        if (isFileUri(uri)) {
            val file = toLocalFile(uri) ?: return uri.toString()
            return runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        }
        return runCatching {
            when {
                DocumentsContract.isDocumentUri(context, uri) -> DocumentsContract.getDocumentId(uri)
                DocumentsContract.isTreeUri(uri) -> DocumentsContract.getTreeDocumentId(uri)
                else -> uri.toString()
            }
        }.getOrNull()
    }

    fun formatDisplayName(context: Context, uri: Uri): String {
        if (isFileUri(uri)) {
            val file = toLocalFile(uri)
            return file?.name?.ifBlank { "Internal Storage" } ?: "Selected Folder"
        }
        val doc = DocumentFile.fromTreeUri(context, uri)
        val docName = doc?.name?.takeIf { it.isNotBlank() }
        if (docName != null) return docName
        val rawId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
        return rawId?.substringAfter(':')?.substringAfterLast('/')?.ifBlank { "Root" } ?: "Selected Folder"
    }

    fun formatDisplayPath(context: Context, uri: Uri): String {
        if (isFileUri(uri)) {
            val file = toLocalFile(uri) ?: return uri.toString()
            val abs = file.absolutePath.replace('\\', '/')
            val primaryRoot = runCatching {
                Environment.getExternalStorageDirectory()?.absolutePath?.replace('\\', '/')
            }.getOrNull()
            return if (!primaryRoot.isNullOrBlank() && abs.startsWith(primaryRoot)) {
                val rel = abs.removePrefix(primaryRoot).trimStart('/')
                if (rel.isEmpty()) "/Internal Storage" else "/Internal Storage/$rel"
            } else {
                abs
            }
        }
        val rawId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
        if (rawId != null) {
            val volume = rawId.substringBefore(':')
            val relative = rawId.substringAfter(':', "").trimStart('/')
            val prefix = if (volume.equals("primary", ignoreCase = true)) "/Internal Storage" else "/$volume"
            return if (relative.isEmpty()) prefix else "$prefix/$relative"
        }
        val name = formatDisplayName(context, uri)
        return "/$name"
    }
}
