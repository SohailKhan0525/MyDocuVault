package com.mydocvault.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mydocvault.data.entity.DocumentEntity
import com.mydocvault.data.entity.FolderEntity
import com.mydocvault.data.repository.VaultRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DocumentViewModel @Inject constructor(
    private val repository: VaultRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val documentId: Long = savedStateHandle.get<Long>("documentId") ?: 0L

    private val _document = MutableStateFlow<DocumentEntity?>(null)
    val document: StateFlow<DocumentEntity?> = _document

    val folders: StateFlow<List<FolderEntity>> = repository.allFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            _document.value = repository.getDocument(documentId)
        }
    }

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    fun clearError() { _error.value = null }

    private fun change(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
                _document.value = repository.getDocument(documentId)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                _error.value = "Couldn’t change this file. Check access and available space."
            }
        }
    }

    fun moveDocument(documentId: Long, folderId: Long?) {
        change { repository.moveDocument(documentId, folderId) }
    }

    fun replaceDocument(documentId: Long, uri: android.net.Uri) {
        change { repository.replaceDocument(documentId, uri) }
    }
}
