package com.mydocvault.utils

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import com.mydocvault.data.preferences.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.IOException

class VaultFileManager(
    private val context: Context,
    private val userPreferences: UserPreferences
) {
    suspend fun getBaseStorageDir(): File = withContext(Dispatchers.IO) {
        val location = userPreferences.storageLocationFlow.first()
        resolveStorageDir(location)
    }

    fun resolveStorageDir(location: String): File {
        val baseDir = when (location) {
            UserPreferences.STORAGE_DOWNLOADS -> {
                val publicDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyDocuVault")
                if (publicDir.exists() || publicDir.mkdirs()) {
                    publicDir
                } else {
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                        ?: File(context.filesDir, "downloads")
                }
            }
            UserPreferences.STORAGE_DOCUMENTS -> {
                val publicDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "MyDocuVault")
                if (publicDir.exists() || publicDir.mkdirs()) {
                    publicDir
                } else {
                    context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
                        ?: File(context.filesDir, "documents")
                }
            }
            else -> {
                File(context.filesDir, "documents")
            }
        }
        baseDir.mkdirs()
        return baseDir
    }

    suspend fun createFolderDirectory(folderRelativePath: String): File = withContext(Dispatchers.IO) {
        val baseDir = getBaseStorageDir()
        val folderDir = if (folderRelativePath.isBlank()) baseDir else resolveSafeChild(baseDir, folderRelativePath)
        folderDir.mkdirs()
        try {
            MediaScannerConnection.scanFile(context, arrayOf(folderDir.absolutePath), null, null)
        } catch (_: Exception) {}
        folderDir
    }

    suspend fun importDocument(
        uri: Uri,
        displayName: String,
        folderRelativePath: String? = null
    ): String = withContext(Dispatchers.IO) {
        val baseDir = getBaseStorageDir()
        val targetDir = if (folderRelativePath.isNullOrBlank()) {
            baseDir
        } else {
            resolveSafeChild(baseDir, folderRelativePath).apply { mkdirs() }
        }

        var cleanName = sanitizeFileName(displayName.trim().ifBlank { "Document" })
        val dotIndex = cleanName.lastIndexOf('.')
        val baseName = if (dotIndex > 0) cleanName.substring(0, dotIndex) else cleanName
        var ext = if (dotIndex > 0) cleanName.substring(dotIndex) else ""
        
        if (ext.isBlank()) {
            val mime = context.contentResolver.getType(uri)
            val detectedExt = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            if (!detectedExt.isNullOrBlank()) {
                ext = ".$detectedExt"
                cleanName = "$baseName$ext"
            }
        }

        var target = resolveSafeChild(targetDir, cleanName)
        if (!target.createNewFile()) {
            var counter = 1
            do {
                target = resolveSafeChild(targetDir, "$baseName ($counter)$ext")
                counter++
            } while (!target.createNewFile())
        }
        target.parentFile?.mkdirs()
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                writeStream(input, target)
            } ?: throw IOException("Unable to open the selected file.")
        } catch (exception: Exception) {
            target.delete()
            throw exception
        }
        
        try {
            MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null, null)
        } catch (_: Exception) {}

        target.absolutePath
    }

    suspend fun renameDocument(currentPath: String, newName: String): String = withContext(Dispatchers.IO) {
        val sourceFile = File(currentPath)
        if (!sourceFile.isFile) throw IOException("This file is no longer available.")
        val parentDir = sourceFile.parentFile ?: return@withContext currentPath

        val sourceExt = sourceFile.extension
        val cleanName = sanitizeFileName(newName.trim())
        val targetName = if (!cleanName.contains('.') && sourceExt.isNotBlank()) {
            "$cleanName.$sourceExt"
        } else {
            cleanName
        }

        var targetFile = resolveSafeChild(parentDir, targetName)
        if (targetFile.absolutePath == sourceFile.absolutePath) return@withContext currentPath

        if (targetFile.exists()) {
            val dot = targetName.lastIndexOf('.')
            val base = if (dot > 0) targetName.substring(0, dot) else targetName
            val ext = if (dot > 0) targetName.substring(dot) else ""
            var counter = 1
            while (targetFile.exists()) {
                targetFile = resolveSafeChild(parentDir, "$base ($counter)$ext")
                counter++
            }
        }

        if (sourceFile.renameTo(targetFile)) {
            try {
                MediaScannerConnection.scanFile(context, arrayOf(sourceFile.absolutePath, targetFile.absolutePath), null, null)
            } catch (_: Exception) {}
            targetFile.absolutePath
        } else {
            try {
                sourceFile.inputStream().use { input ->
                    targetFile.outputStream().use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }
                if (!sourceFile.delete()) throw IOException("Couldn’t move this file.")
                try {
                    MediaScannerConnection.scanFile(context, arrayOf(sourceFile.absolutePath, targetFile.absolutePath), null, null)
                } catch (_: Exception) {}
                targetFile.absolutePath
            } catch (error: Exception) {
                targetFile.delete()
                throw error
            }
        }
    }

    // Keep the old and new roots so only paths that actually moved are rewritten.
    suspend fun renameFolder(oldRelativePath: String, newRelativePath: String): List<Pair<File, File>> =
        withContext(Dispatchers.IO) {
            val moves = listOf(UserPreferences.STORAGE_DOCUMENTS, UserPreferences.STORAGE_DOWNLOADS,
                UserPreferences.STORAGE_INTERNAL).map { resolveStorageDir(it).canonicalFile }.distinct().map { base ->
                resolveSafeChild(base, oldRelativePath) to resolveSafeChild(base, newRelativePath)
            }.filter { it.first.isDirectory }
            require(moves.none { it.second.exists() }) { "A folder with this name already exists." }
            val moved = mutableListOf<Pair<File, File>>()
            try {
                for ((old, new) in moves) {
                    new.parentFile?.mkdirs()
                    if (!old.renameTo(new)) throw IOException("Couldn’t rename this folder.")
                    moved.add(old to new)
                }
                moved
            } catch (failure: Exception) {
                moved.asReversed().forEach { (old, new) -> new.renameTo(old) }
                throw failure
            }
        }

    suspend fun replaceDocument(path: String, uri: Uri) = withContext(Dispatchers.IO) {
        val target = File(path)
        val temp = File.createTempFile(".replacement-", ".part", target.parentFile)
        try {
            context.contentResolver.openInputStream(uri)?.use { writeStream(it, temp) }
                ?: throw IOException("Unable to read replacement file.")
            java.nio.file.Files.move(temp.toPath(), target.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
        runCatching { MediaScannerConnection.scanFile(context, arrayOf(path), null, null) }
        Unit
    }

    fun deleteDocument(path: String) {
        val target = File(path)
        if (target.exists()) {
            if (!target.delete()) throw IOException("Couldn’t remove this file.")
            try {
                MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
            } catch (_: Exception) {}
        }
    }

    fun deleteFolder(folderRelativePath: String) {
        val dirs = listOf(
            resolveStorageDir(UserPreferences.STORAGE_DOCUMENTS),
            resolveStorageDir(UserPreferences.STORAGE_DOWNLOADS),
            resolveStorageDir(UserPreferences.STORAGE_INTERNAL)
        )
        dirs.forEach { base ->
            val target = resolveSafeChild(base, folderRelativePath)
            if (target.exists()) {
                // Only remove the now-empty directory. Other files may share this public path.
                target.delete()
                try {
                    MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null, null)
                } catch (_: Exception) {}
            }
        }
    }

    suspend fun moveDocument(currentPath: String, newFolderRelativePath: String?): String = withContext(Dispatchers.IO) {
        val sourceFile = File(currentPath)
        if (!sourceFile.isFile) throw IOException("This file is no longer available.")
        val baseDir = getBaseStorageDir()
        val targetDir = if (newFolderRelativePath.isNullOrBlank()) baseDir else resolveSafeChild(baseDir, newFolderRelativePath)
        targetDir.mkdirs()
        var targetFile = resolveSafeChild(targetDir, sourceFile.name)
        if (targetFile == sourceFile) return@withContext currentPath
        if (targetFile.exists()) {
            val dotIndex = sourceFile.name.lastIndexOf('.')
            val baseName = if (dotIndex > 0) sourceFile.name.substring(0, dotIndex) else sourceFile.name
            val ext = if (dotIndex > 0) sourceFile.name.substring(dotIndex) else ""
            var counter = 1
            while (targetFile.exists()) {
                targetFile = resolveSafeChild(targetDir, "$baseName ($counter)$ext")
                counter++
            }
        }
        if (sourceFile.renameTo(targetFile)) {
            try {
                MediaScannerConnection.scanFile(context, arrayOf(sourceFile.absolutePath, targetFile.absolutePath), null, null)
            } catch (_: Exception) {}
            targetFile.absolutePath
        } else {
            try {
                sourceFile.inputStream().use { input ->
                    targetFile.outputStream().use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }
                if (!sourceFile.delete()) throw IOException("Couldn’t move this file.")
                try {
                    MediaScannerConnection.scanFile(context, arrayOf(sourceFile.absolutePath, targetFile.absolutePath), null, null)
                } catch (_: Exception) {}
                targetFile.absolutePath
            } catch (error: Exception) {
                targetFile.delete()
                throw error
            }
        }
    }

    private fun resolveSafeChild(parent: File, childPath: String): File {
        val canonicalParent = parent.canonicalFile
        val result = File(canonicalParent, childPath).canonicalFile
        val prefix = canonicalParent.path + File.separator
        require(result.path.startsWith(prefix)) { "Invalid file path." }
        return result
    }

    private fun sanitizeFileName(name: String): String {
        val safe = name
            .filterNot { it.isISOControl() }
            .replace('/', '_')
            .replace('\\', '_')
            .trim()
            .trim('.')
        return safe.ifBlank { "Document" }
    }

    private fun writeStream(input: InputStream, target: File) {
        FileOutputStream(target).use { output ->
            input.copyTo(output)
            output.flush()
        }
    }
}
