package com.orbitfiles.app.domain.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileVisibilityPolicyTest {

    @Test
    fun hidesDotFilesAndOemDotFolders() {
        val hiddenPaths = listOf(
            "/storage/emulated/0/.\$recycle_bin\$",
            "/storage/emulated/0/.temp",
            "/storage/emulated/0/.VivoBrowser",
            "/storage/emulated/0/.vivocrash",
            "/storage/emulated/0/.vivoFileRecycleBin",
            "/storage/emulated/0/.yuetu_unlock",
            "/storage/emulated/0/Download/.nomedia",
            "/storage/emulated/0/.hidden/subfolder/movie.mkv"
        )
        hiddenPaths.forEach { path ->
            assertTrue("Expected hidden/protected: $path", FileVisibilityPolicy.isHiddenOrProtected(path))
        }
    }

    @Test
    fun hidesVitalSystemEntries() {
        val systemPaths = listOf(
            "/storage/emulated/0/LOST.DIR",
            "/storage/emulated/0/System Volume Information",
            "/storage/emulated/0/\$RECYCLE.BIN",
            "/storage/emulated/0/Download/Thumbs.db",
            "/storage/emulated/0/Documents/desktop.ini",
            "/storage/emulated/0/Pictures/.DS_Store"
        )
        systemPaths.forEach { path ->
            assertTrue("Expected system path hidden: $path", FileVisibilityPolicy.isHiddenOrProtected(path))
        }
    }

    @Test
    fun blocksAndroidSystemFolders() {
        val androidPaths = listOf(
            "/storage/emulated/0/Android",
            "/storage/emulated/0/Android/",
            "/storage/emulated/0/Android/data",
            "/storage/emulated/0/Android/data/com.example.app",
            "/storage/emulated/0/Android/obb",
            "/storage/emulated/0/Android/media",
            "/storage/1234-5678/Android",
            "/sdcard/Android"
        )
        androidPaths.forEach { path ->
            assertTrue("Expected Android folder blocked: $path", FileVisibilityPolicy.isAndroidSystemFolder(path))
            assertTrue("Expected Android folder hidden: $path", FileVisibilityPolicy.isHiddenOrProtected(path))
        }
    }

    @Test
    fun keepsNormalUserFoldersAndFilesVisible() {
        val userPaths = listOf(
            "/storage/emulated/0/Download",
            "/storage/emulated/0/DCIM",
            "/storage/emulated/0/Server files",
            "/storage/emulated/0/Documents/Android-Notes",
            "/storage/emulated/0/Documents/Android-Notes/notes.txt",
            "/storage/emulated/0/Movies/Inception.mkv"
        )
        userPaths.forEach { path ->
            assertFalse("Expected user path visible: $path", FileVisibilityPolicy.isAndroidSystemFolder(path))
            assertFalse("Expected user path visible: $path", FileVisibilityPolicy.isHiddenOrProtected(path))
        }
    }
}
