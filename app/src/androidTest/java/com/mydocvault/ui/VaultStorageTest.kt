package com.mydocvault.ui

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.mydocvault.data.db.VaultDatabase
import com.mydocvault.data.preferences.UserPreferences
import com.mydocvault.data.repository.VaultRepositoryImpl
import com.mydocvault.utils.BackupManager
import com.mydocvault.utils.VaultAccess
import com.mydocvault.utils.VaultFileManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class VaultStorageTest {
    @Test fun nestedRenameDuplicateImportFailedReplaceAndRestore() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val root = java.nio.file.Files.createTempDirectory(app.cacheDir.toPath(), "vault-check").toFile()
        val testContext = object : ContextWrapper(app) {
            override fun getFilesDir() = root
            override fun getExternalFilesDir(type: String?) = File(root, type ?: "external").apply { mkdirs() }
            override fun getDatabasePath(name: String) = if (File(name).isAbsolute) File(name) else File(root, name)
            override fun getApplicationContext(): Context = this
        }
        val database = Room.databaseBuilder(testContext, VaultDatabase::class.java, "vault.db").build()
        val access = VaultAccess()
        val manager = BackupManager(testContext, access, database)
        val repo = VaultRepositoryImpl(database.folderDao(), database.documentDao(), database, access,
            VaultFileManager(testContext, UserPreferences(app)))
        try {
            val parent = repo.createFolder("Test parent ${root.name}", null)
            val child = repo.createFolder("Inside", parent)
            val source = File(root, "example.md").apply { writeText("First") }
            val first = repo.importDocument(Uri.fromFile(source), "example.md", child, "text", "Test note")
            source.writeText("Second")
            val second = repo.importDocument(Uri.fromFile(source), "example.md", child, "text")
            assertEquals("example (1).md", repo.getDocument(second)?.name)
            repo.renameFolder(parent, "Renamed ${root.name}")
            val firstFile = File(requireNotNull(repo.getDocument(first)).filePath)
            assertEquals("First", firstFile.readText())
            assertTrue(runCatching { repo.replaceDocument(first, Uri.fromFile(File(root, "missing"))) }.isFailure)
            assertEquals("First", firstFile.readText())
            val backup = requireNotNull(manager.writeBackup())
            val invalid = File(root, "invalid.zip")
            ZipOutputStream(invalid.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("db/vault.db"))
                zip.write("invalid".toByteArray())
            }
            assertFalse(manager.restoreBackup(invalid))
            assertEquals("First", firstFile.readText())
            repo.deleteDocument(first)
            assertTrue(manager.restoreSnapshot(backup))
            assertEquals("First", File(requireNotNull(repo.getDocument(first)).filePath).readText())
            assertEquals("Test note", repo.getDocument(first)?.notes)
            assertEquals("Second", File(requireNotNull(repo.getDocument(second)).filePath).readText())
        } finally {
            database.close()
            root.deleteRecursively()
        }
    }
}
