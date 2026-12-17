package com.mydocvault.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mydocvault.data.entity.DocumentEntity
import com.mydocvault.data.entity.starKey
import com.mydocvault.data.preferences.UserPreferences
import com.mydocvault.data.repository.VaultRepository
import com.mydocvault.utils.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: VaultRepository,
    private val prefs: UserPreferences,
    private val updateChecker: UpdateChecker,
    state: SavedStateHandle
) : ViewModel() {
    val folderId = state.get<Long>("folderId")
    private val sharing = SharingStarted.WhileSubscribed(5_000)
    val folder = (folderId?.let(repository::folderById) ?: flowOf(null))
        .stateIn(viewModelScope, sharing, null)
    val folders = (if (folderId == null) repository.allFolders() else repository.foldersByParent(folderId))
        .stateIn(viewModelScope, sharing, emptyList())
    val documents = (if (folderId == null) repository.allDocuments() else repository.documentsByFolder(folderId))
        .stateIn(viewModelScope, sharing, emptyList())
    val stars = prefs.starredFiles.stateIn(viewModelScope, sharing, emptySet())

    private val _importProgress = MutableStateFlow<String?>(null)
    val importProgress = _importProgress.asStateFlow()

    private val _updateInfo = MutableStateFlow<UpdateInfo?>(null)
    val updateInfo: StateFlow<UpdateInfo?> = _updateInfo.asStateFlow()

    private val _downloadProgress = MutableStateFlow<Int?>(null)
    val downloadProgress: StateFlow<Int?> = _downloadProgress.asStateFlow()

    private val _isCreatingPdf = MutableStateFlow(false)
    val isCreatingPdf: StateFlow<Boolean> = _isCreatingPdf.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    fun createPdfFromImages(context: Context, imageUris: List<Uri>) {
        if (imageUris.isEmpty()) return
        if (imageUris.size > ImageToPdfConverter.MAX_IMAGES) {
            _actionMessage.value = "Choose up to 100 images per PDF."
            return
        }
        if (_isCreatingPdf.value) return

        viewModelScope.launch {
            _isCreatingPdf.value = true
            _actionMessage.value = null
            var generatedPdf: File? = null
            try {
                val createdPdf = ImageToPdfConverter(context).convert(imageUris)
                generatedPdf = createdPdf
                val pdfName = "Images_" + System.currentTimeMillis() + ".pdf"
                repository.importDocument(
                    uri = Uri.fromFile(createdPdf),
                    displayName = pdfName,
                    folderId = folderId,
                    fileType = "pdf",
                    notes = "Created from " + imageUris.size + " images"
                )
                _actionMessage.value = "PDF created from " + imageUris.size + " images and saved to your vault."
            } catch (exception: Exception) {
                _actionMessage.value = exception.message?.take(180)
                    ?: "Could not create the PDF. Check the selected files and available storage."
            } finally {
                generatedPdf?.delete()
                _isCreatingPdf.value = false
            }
        }
    }

    fun checkForUpdate(context: Context) {
        viewModelScope.launch {
            try {
                val info = updateChecker.checkForUpdate(context, "SohailKhan0525", "MyDocuVault")
                _updateInfo.value = info
            } catch (_: Exception) {}
        }
    }

    fun downloadAndInstall(context: Context, apkUrl: String) {
        viewModelScope.launch {
            try {
                _downloadProgress.value = 0
                val file = updateChecker.downloadApk(context, apkUrl) { percent ->
                    _downloadProgress.value = percent
                }
                updateChecker.startInstall(context, file)
                _updateInfo.value = null
            } catch (_: Exception) {
                _updateInfo.value = null
                _actionMessage.value = "Could not install the update. Check your connection and try again."
            } finally {
                _downloadProgress.value = null
            }
        }
    }

    fun dismissUpdateDialog() {
        _updateInfo.value = null
    }

    private fun change(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                _actionMessage.value = e.message?.take(140) ?: "Couldn’t save that change."
            }
        }
    }

    fun toggleStar(doc: DocumentEntity) = change { prefs.toggleStar(doc.starKey) }
    fun createFolder(name: String) = change { repository.createFolder(name, folderId) }
    fun renameFolder(id: Long, name: String) = change { repository.renameFolder(id, name) }
    fun deleteFolder(id: Long) = change { repository.deleteFolderRecursive(id) }
    fun renameDocument(id: Long, name: String) = change { repository.renameDocument(id, name) }
    fun deleteDocument(id: Long) = change { repository.deleteDocument(id) }

    fun importFiles(context: Context, uris: List<Uri>) {
        if (uris.isEmpty() || _importProgress.value != null) return
        val app = context.applicationContext
        change {
            var saved = 0
            try {
                for ((index, uri) in uris.withIndex()) {
                    _importProgress.value = "Saving ${index + 1} of ${uris.size}"
                    try {
                        val name = withContext(Dispatchers.IO) { getDocumentDisplayName(app, uri) }
                        repository.importDocument(uri, name, folderId, FileType.fromFileName(name).raw)
                        saved++
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // A revoked provider grant must not cancel the remaining selections.
                    }
                }
                _actionMessage.value = when {
                    saved != uris.size -> "Saved $saved of ${uris.size}. Check file access and available space."
                    saved == 1 -> "File saved"
                    else -> "$saved files saved"
                }
            } finally {
                _importProgress.value = null
            }
        }
    }
}
