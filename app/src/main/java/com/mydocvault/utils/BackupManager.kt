package com.mydocvault.utils

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import com.mydocvault.data.entity.DocumentEntity
import com.mydocvault.data.entity.FolderEntity
import kotlinx.coroutines.sync.withLock
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import com.mydocvault.data.db.VaultDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val access: VaultAccess,
    private val db: VaultDatabase
) {
    companion object {
        private const val DB_NAME = "vault.db"
        private const val DOCS_ENTRY_PREFIX = "documents/"
        private const val DB_ENTRY = "db/$DB_NAME"
        private const val DB_WAL_ENTRY = "db/$DB_NAME-wal"
        private const val DB_SHM_ENTRY = "db/$DB_NAME-shm"
        private const val BACKUP_DIR_NAME = "MyDocuVaultBackup"
        private const val BACKUP_FILE_PREFIX = "MyDocuVault_backup_"
        private const val BACKUP_FILE_SUFFIX = ".zip"
        private const val MAX_RESTORE_ENTRIES = 50_000
        private const val MAX_RESTORE_BYTES = 2L * 1024 * 1024 * 1024
    }

    private val docsDir: File get() = File(context.filesDir, "documents")

    suspend fun createBackup(): File? = try {
        writeBackup()
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    internal suspend fun writeBackup(): File? = access.lock.withLock {
        withContext(Dispatchers.IO) {
            val dir = getOrCreateBackupDir() ?: return@withContext null
            val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS"))
            val backup = File(dir, "$BACKUP_FILE_PREFIX$timestamp$BACKUP_FILE_SUFFIX")
            val pending = File(dir, ".${backup.name}.part")
            try {
                // Snapshot only after committed WAL pages reach the database file.
                db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use {
                    check(it.moveToFirst() && it.getInt(0) == 0)
                }
                val database = File(requireNotNull(db.openHelper.writableDatabase.path))
                check(database.isFile)
                var bytes = 0L
                var count = 0
                ZipOutputStream(FileOutputStream(pending).buffered()).use { zip ->
                    fun add(file: File, entry: String) {
                        count++
                        require(count <= MAX_RESTORE_ENTRIES)
                        zip.putNextEntry(ZipEntry(entry))
                        bytes += file.inputStream().use { copyStream(it, zip, MAX_RESTORE_BYTES - bytes) }
                        zip.closeEntry()
                    }
                    add(database, DB_ENTRY)
                    docsDir.walkTopDown().onFail { _, error -> throw error }.filter { it.isFile }.forEach { file ->
                        add(file, DOCS_ENTRY_PREFIX + file.relativeTo(docsDir).path)
                    }
                }
                Files.move(pending.toPath(), backup.toPath(), StandardCopyOption.ATOMIC_MOVE)
                dir.listFiles()?.filter { it.isFile && it != backup && it.name.startsWith(BACKUP_FILE_PREFIX) &&
                    it.name.endsWith(BACKUP_FILE_SUFFIX) }?.forEach { it.delete() }
                backup
            } finally {
                pending.delete()
            }
        }
    }

    suspend fun restoreBackup(zipFile: File): Boolean = access.lock.withLock {
        try {
            withContext(Dispatchers.IO + NonCancellable) { restoreSnapshot(zipFile) }
        } catch (_: Exception) {
            false
        }
    }

    internal suspend fun restoreSnapshot(zipFile: File): Boolean {
        val tempDir = File(context.cacheDir, "restore_tmp_${System.currentTimeMillis()}")
        return try {
            check(tempDir.mkdirs())

            // Extract zip to temp dir
            var extractedBytes = 0L
            var extractedEntries = 0
            val canonicalTempRoot = tempDir.canonicalFile
            ZipInputStream(FileInputStream(zipFile).buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    extractedEntries++
                    if (extractedEntries > MAX_RESTORE_ENTRIES) {
                        throw IOException("Backup contains too many entries.")
                    }

                    require(entry.name.startsWith(DOCS_ENTRY_PREFIX) ||
                        entry.name in setOf(DB_ENTRY, DB_WAL_ENTRY, DB_SHM_ENTRY, "db/"))
                    require(".." !in entry.name.split('/'))
                    val outFile = File(canonicalTempRoot, entry.name).canonicalFile
                    require(entry.isDirectory || !outFile.exists())
                    val rootPrefix = canonicalTempRoot.path + File.separator
                    if (outFile.path != canonicalTempRoot.path && !outFile.path.startsWith(rootPrefix)) {
                        throw IOException("Backup contains an unsafe file path.")
                    }

                    if (entry.isDirectory) {
                        if (!outFile.exists() && !outFile.mkdirs()) {
                            throw IOException("Could not prepare restore directory.")
                        }
                    } else {
                        outFile.parentFile?.let { parent ->
                            if (!parent.exists() && !parent.mkdirs()) {
                                throw IOException("Could not prepare restore directory.")
                            }
                        }
                        val remaining = MAX_RESTORE_BYTES - extractedBytes
                        if (remaining <= 0L) throw IOException("Backup exceeds the restore size limit.")
                        extractedBytes += FileOutputStream(outFile).use { out ->
                            copyStream(zis, out, remaining)
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            if (!File(tempDir, DB_ENTRY).isFile) {
                throw IOException("This file is not a valid MyDocuVault backup.")
            }

            val extracted = File(tempDir, "documents").apply { mkdirs() }
            val (folders, documents) = readSnapshot(File(tempDir, DB_ENTRY), extracted)
            val previous = File(context.filesDir, ".previous-${tempDir.name}")
            val hadFiles = docsDir.exists()
            if (hadFiles) check(docsDir.renameTo(previous))
            try {
                check(extracted.renameTo(docsDir))
                // Import just the data into the existing Room schema. Never install a supplied database.
                db.withTransaction {
                    db.openHelper.writableDatabase.execSQL("DELETE FROM documents")
                    db.openHelper.writableDatabase.execSQL("DELETE FROM folders")
                    folders.forEach { db.folderDao().insert(it) }
                    documents.forEach { db.documentDao().insert(it) }
                }
            } catch (failure: Exception) {
                if (!extracted.exists()) docsDir.renameTo(extracted)
                if (hadFiles) previous.renameTo(docsDir)
                throw failure
            }
            previous.deleteRecursively()
            true
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun readSnapshot(source: File, extracted: File): Pair<List<FolderEntity>, List<DocumentEntity>> {
        val folders = mutableListOf<FolderEntity>()
        val documents = mutableListOf<DocumentEntity>()
        val allowed = listOfNotNull(docsDir, File(context.filesDir, "downloads"),
            context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS),
            context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS),
            File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOCUMENTS), "MyDocuVault"),
            File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "MyDocuVault")
        ).map { it.canonicalPath + File.separator }
        SQLiteDatabase.openDatabase(source.path, null,
            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS, { }).use { snapshot ->
            require(snapshot.version in 1..2 && snapshot.isDatabaseIntegrityOk)
            snapshot.rawQuery("SELECT id, name, parentFolderId FROM folders", null).use { rows ->
                while (rows.moveToNext()) {
                    require(folders.size < MAX_RESTORE_ENTRIES)
                    folders.add(FolderEntity(rows.getLong(0), rows.getString(1), if (rows.isNull(2)) null else rows.getLong(2)))
                }
            }
            val byId = folders.associateBy { it.id }
            require(byId.size == folders.size)
            val verified = mutableSetOf<Long>()
            for (folder in folders) {
                var id: Long? = folder.id
                val chain = mutableSetOf<Long>()
                while (id != null && id !in verified) {
                    require(id > 0 && chain.add(id))
                    id = requireNotNull(byId[id]).parentFolderId
                }
                verified.addAll(chain)
            }
            val notes = if (snapshot.version == 1) "NULL" else "notes"
            snapshot.rawQuery("SELECT id, name, folderId, filePath, fileType, $notes, createdAt, updatedAt FROM documents", null).use { rows ->
                while (rows.moveToNext()) {
                    require(documents.size < MAX_RESTORE_ENTRIES)
                    val parent = if (rows.isNull(2)) null else rows.getLong(2)
                    require(parent == null || parent in byId)
                    val path = File(rows.getString(3)).canonicalPath
                    require(allowed.any { path.startsWith(it) })
                    if (path.startsWith(allowed.first())) require(File(extracted, path.removePrefix(allowed.first())).isFile)
                    documents.add(DocumentEntity(rows.getLong(0), rows.getString(1), parent, path,
                        rows.getString(4), rows.getString(5), rows.getLong(6), rows.getLong(7)))
                }
            }
        }
        require(documents.all { it.id > 0 } && documents.distinctBy { it.id }.size == documents.size)
        return folders to documents
    }

    private fun getOrCreateBackupDir(): File? {
        return try {
            // Use app-specific external storage which requires no permissions on any API level.
            // Falls back to internal storage if external storage is unavailable.
            val dir = context.getExternalFilesDir(BACKUP_DIR_NAME)
                ?: File(context.filesDir, BACKUP_DIR_NAME)
            dir.apply { mkdirs() }
        } catch (_: Exception) {
            null
        }
    }

    private fun copyStream(input: InputStream, output: java.io.OutputStream, maxBytes: Long): Long {
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val bytesRead = input.read(buffer)
            if (bytesRead == -1) break
            total += bytesRead
            if (total > maxBytes) throw IOException("Backup exceeds the restore size limit.")
            output.write(buffer, 0, bytesRead)
        }
        return total
    }
}
