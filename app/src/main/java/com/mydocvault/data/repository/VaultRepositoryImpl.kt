package com.mydocvault.data.repository

import android.net.Uri
import androidx.room.withTransaction
import com.mydocvault.data.db.VaultDatabase
import com.mydocvault.utils.FileType
import com.mydocvault.utils.VaultAccess
import kotlinx.coroutines.sync.withLock
import java.io.File
import com.mydocvault.data.dao.DocumentDao
import com.mydocvault.data.dao.FolderDao
import com.mydocvault.data.entity.DocumentEntity
import com.mydocvault.data.entity.FolderEntity
import com.mydocvault.utils.VaultFileManager
import javax.inject.Inject

class VaultRepositoryImpl @Inject constructor(
    private val folderDao: FolderDao,
    private val documentDao: DocumentDao,
    private val db: VaultDatabase,
    private val access: VaultAccess,
    private val fileManager: VaultFileManager
) : VaultRepository {
    override fun foldersByParent(parentId: Long?) = folderDao.getFoldersByParent(parentId)

    override fun allFolders() = folderDao.getAllFolders()

    override fun documentsByFolder(folderId: Long?) = documentDao.getDocumentsByFolder(folderId)

    override fun allDocuments() = documentDao.getAllDocuments()

    override fun searchDocuments(query: String) = documentDao.searchDocuments(query)

    override fun searchDocumentsInFolder(folderId: Long?, query: String) = documentDao.searchDocumentsInFolder(folderId, query)

    override fun searchFolders(query: String) = folderDao.searchFolders(query)

    override fun searchSubfolders(parentId: Long?, query: String) = folderDao.searchFoldersByParent(parentId, query)

    override fun folderById(folderId: Long) = folderDao.getFolderByIdFlow(folderId)

    override suspend fun getFolder(folderId: Long): FolderEntity? = folderDao.getFolderById(folderId)

    override suspend fun getDocument(documentId: Long): DocumentEntity? = documentDao.getDocumentById(documentId)

    private fun sanitizeFolderSegment(name: String): String =
        name.replace("[^A-Za-z0-9._ -]".toRegex(), "_").trim().trim('.').ifBlank { "Folder" }

    private suspend fun getFolderRelativePath(folderId: Long?): String {
        if (folderId == null || folderId == 0L) return ""
        val segments = mutableListOf<String>()
        var currentId: Long? = folderId
        val seen = mutableSetOf<Long>()
        while (currentId != null && currentId != 0L) {
            require(seen.add(currentId)) { "Invalid folder hierarchy." }
            val folder = folderDao.getFolderById(currentId) ?: break
            segments.add(0, sanitizeFolderSegment(folder.name))
            currentId = folder.parentFolderId
        }
        return segments.joinToString("/")
    }

    override suspend fun createFolder(name: String, parentId: Long?): Long = access.lock.withLock {
        if (parentId != null) requireNotNull(folderDao.getFolderById(parentId)) { "Folder no longer exists." }
        val sanitizedName = sanitizeFolderSegment(name)
        folderDao.getFoldersByParentOnce(parentId).firstOrNull {
            sanitizeFolderSegment(it.name).equals(sanitizedName, ignoreCase = true)
        }?.let { return@withLock it.id }
        val id = folderDao.insert(FolderEntity(name = name, parentFolderId = parentId))
        val parentPath = getFolderRelativePath(parentId)
        val fullPath = if (parentPath.isEmpty()) sanitizedName else "$parentPath/$sanitizedName"
        try {
            fileManager.createFolderDirectory(fullPath)
        } catch (_: Exception) {
            // best-effort disk creation
        }
        id
    }

    override suspend fun renameFolder(folderId: Long, newName: String) = access.lock.withLock {
        val folder = folderDao.getFolderById(folderId) ?: return@withLock
        val oldPath = getFolderRelativePath(folderId)
        val segment = sanitizeFolderSegment(newName)
        val parent = getFolderRelativePath(folder.parentFolderId)
        val newPath = if (parent.isBlank()) segment else "$parent/$segment"
        require(folderDao.getFoldersByParentOnce(folder.parentFolderId).none {
            it.id != folderId && sanitizeFolderSegment(it.name).equals(segment, ignoreCase = true)
        }) { "A folder with this name already exists." }
        val moves = if (oldPath == newPath) emptyList() else fileManager.renameFolder(oldPath, newPath)
        try {
            db.withTransaction {
                folderDao.update(folder.copy(name = newName))
                if (moves.isNotEmpty()) documentDao.getAllDocumentsOnce().forEach { doc ->
                    val path = File(doc.filePath).canonicalPath
                    val (old, new) = moves.firstOrNull { path.startsWith(it.first.path + File.separator) }
                        ?: return@forEach
                    documentDao.update(doc.copy(filePath = new.path + path.removePrefix(old.path)))
                }
            }
        } catch (error: Exception) {
            moves.asReversed().forEach { (old, new) -> new.renameTo(old) }
            throw error
        }
    }

    override suspend fun deleteFolderRecursive(folderId: Long) = access.lock.withLock { deleteContents(folderId) }

    private suspend fun deleteContents(folderId: Long) {
        val folderPath = getFolderRelativePath(folderId)
        val children = folderDao.getFoldersByParentOnce(folderId)
        children.forEach { child ->
            deleteContents(child.id)
        }
        val docs = documentDao.getDocumentsByFolderOnce(folderId)
        docs.forEach { doc ->
            fileManager.deleteDocument(doc.filePath)
            documentDao.delete(doc)
        }
        folderDao.deleteById(folderId)
        if (folderPath.isNotEmpty()) {
            try {
                fileManager.deleteFolder(folderPath)
            } catch (_: Exception) {}
        }
    }

    override suspend fun importDocument(
        uri: Uri,
        displayName: String,
        folderId: Long?,
        fileType: String,
        notes: String?
    ): Long = access.lock.withLock {
        if (folderId != null) requireNotNull(folderDao.getFolderById(folderId)) { "Folder no longer exists." }
        val folderPath = getFolderRelativePath(folderId)
        val path = fileManager.importDocument(uri, displayName, folderPath.ifBlank { null })
        val now = System.currentTimeMillis()
        val doc = DocumentEntity(
            name = File(path).name,
            folderId = folderId,
            filePath = path,
            fileType = fileType,
            notes = notes,
            createdAt = now,
            updatedAt = now
        )
        try {
            documentDao.insert(doc)
        } catch (failure: Exception) {
            if (failure !is kotlinx.coroutines.CancellationException) File(path).delete()
            throw failure
        }
    }

    override suspend fun renameDocument(documentId: Long, newName: String) = access.lock.withLock {
        val doc = documentDao.getDocumentById(documentId) ?: return@withLock
        val newFilePath = fileManager.renameDocument(doc.filePath, newName)
        val finalDisplayName = java.io.File(newFilePath).name
        documentDao.update(doc.copy(name = finalDisplayName, filePath = newFilePath,
            fileType = FileType.fromFileName(finalDisplayName).raw, updatedAt = System.currentTimeMillis()))
    }

    override suspend fun deleteDocument(documentId: Long) = access.lock.withLock {
        val doc = documentDao.getDocumentById(documentId) ?: return@withLock
        fileManager.deleteDocument(doc.filePath)
        documentDao.delete(doc)
    }

    override suspend fun replaceDocument(documentId: Long, uri: Uri) = access.lock.withLock {
        val doc = documentDao.getDocumentById(documentId) ?: return@withLock
        fileManager.replaceDocument(doc.filePath, uri)
        documentDao.update(doc.copy(updatedAt = System.currentTimeMillis()))
    }

    override suspend fun moveDocument(documentId: Long, newFolderId: Long?) = access.lock.withLock {
        val doc = documentDao.getDocumentById(documentId) ?: return@withLock
        if (newFolderId != null) requireNotNull(folderDao.getFolderById(newFolderId)) { "Folder no longer exists." }
        val newFolderPath = getFolderRelativePath(newFolderId)
        val newFilePath = fileManager.moveDocument(doc.filePath, newFolderPath.ifBlank { null })
        documentDao.update(doc.copy(folderId = newFolderId, filePath = newFilePath,
            name = File(newFilePath).name, updatedAt = System.currentTimeMillis()))
    }
}
