package com.mydocvault.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mydocvault.data.preferences.UserPreferences
import com.mydocvault.utils.BackupManager
import com.mydocvault.utils.UpdateChecker
import com.mydocvault.utils.UpdateInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.io.File
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val prefs: UserPreferences,
    private val updateChecker: UpdateChecker,
    private val backupManager: BackupManager
) : ViewModel() {
    val biometricEnabled: StateFlow<Boolean> = prefs.biometricEnabledFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )

    val storageLocation: StateFlow<String> = prefs.storageLocationFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        UserPreferences.STORAGE_INTERNAL
    )

    fun setStorageLocation(location: String) {
        viewModelScope.launch {
            prefs.setStorageLocation(location)
        }
    }

    private val _updateInfo = MutableStateFlow<UpdateInfo?>(null)
    val updateInfo: StateFlow<UpdateInfo?> = _updateInfo

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking

    private val _downloadProgress = MutableStateFlow<Int?>(null)
    val downloadProgress: StateFlow<Int?> = _downloadProgress

    // Backup / Restore state
    private val _isBackingUp = MutableStateFlow(false)
    val isBackingUp: StateFlow<Boolean> = _isBackingUp

    private val _isRestoring = MutableStateFlow(false)
    val isRestoring: StateFlow<Boolean> = _isRestoring

    private val _backupMessage = MutableStateFlow<String?>(null)
    val backupMessage: StateFlow<String?> = _backupMessage

    private val _restartApp = MutableStateFlow(false)
    val restartApp: StateFlow<Boolean> = _restartApp

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setBiometricEnabled(enabled)
        }
    }

    fun checkForUpdate(context: Context, owner: String, repo: String) {
        viewModelScope.launch {
            _isChecking.value = true
            _error.value = null
            try {
                val info = updateChecker.checkForUpdate(context, owner, repo, retryNetworkErrors = true)
                _updateInfo.value = info
                if (info == null) {
                    _error.value = "You're up to date! No newer version found."
                }
            } catch (_: Exception) {
                _error.value = "Could not check for updates. Please check your internet connection."
            } finally {
                _isChecking.value = false
            }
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
                _error.value = "Download failed. Please try again."
            } finally {
                _downloadProgress.value = null
            }
        }
    }

    fun createBackup() {
        viewModelScope.launch {
            _isBackingUp.value = true
            val file = backupManager.createBackup()
            _backupMessage.value = if (file != null) {
                "Backup saved.\nLocation: ${file.absolutePath}"
            } else {
                "Backup failed. Please try again."
            }
            _isBackingUp.value = false
        }
    }

    fun restoreBackup(context: Context, uri: android.net.Uri) {
        if (_isRestoring.value || _isBackingUp.value) return
        _isRestoring.value = true
        viewModelScope.launch {
            val success = try {
                withContext(Dispatchers.IO) {
                    val temp = File.createTempFile("restore-", ".zip", context.cacheDir)
                    try {
                        val input = context.contentResolver.openInputStream(uri) ?: return@withContext false
                        input.use { source ->
                            temp.outputStream().use { dest ->
                                val buffer = ByteArray(65536)
                                var total = 0L
                                while (true) {
                                    val len = source.read(buffer)
                                    if (len < 0) break
                                    total += len
                                    if (total > 2_200_000_000L) return@withContext false
                                    dest.write(buffer, 0, len)
                                }
                            }
                        }
                        backupManager.restoreBackup(temp)
                    } finally {
                        temp.delete()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            } finally {
                _isRestoring.value = false
            }
            if (success) _restartApp.value = true
            else _backupMessage.value = "Couldn’t restore this backup. Check the file and available space."
        }
    }

    fun clearUpdateInfo() {
        _updateInfo.value = null
    }

    fun clearError() {
        _error.value = null
    }

    fun clearBackupMessage() {
        _backupMessage.value = null
    }

    fun setBackupMessage(message: String) {
        _backupMessage.value = message
    }
}
