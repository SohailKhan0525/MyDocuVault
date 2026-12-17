package com.mydocvault.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import com.mydocvault.data.preferences.UserPreferences
import com.mydocvault.ui.components.ReleaseAlertSetting
import com.mydocvault.ui.navigation.NavRoutes
import com.mydocvault.viewmodel.SettingsViewModel
import kotlinx.coroutines.flow.MutableStateFlow

private enum class SettingsSection(val title: String, val icon: ImageVector) {
    Security("Security", Icons.Outlined.Security),
    Storage("Storage", Icons.Outlined.Folder),
    Backup("Backup and restore", Icons.Outlined.Backup),
    Updates("Updates", Icons.Outlined.SystemUpdate)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    navController: NavController,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val biometricEnabled by viewModel.biometricEnabled.collectAsState()
    val storageLocation by viewModel.storageLocation.collectAsState()
    val updateInfo by viewModel.updateInfo.collectAsState()
    val isChecking by viewModel.isChecking.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()
    val error by viewModel.error.collectAsState()
    val isBackingUp by viewModel.isBackingUp.collectAsState()
    val isRestoring by viewModel.isRestoring.collectAsState()
    val backupMessage by viewModel.backupMessage.collectAsState()
    val restartApp by viewModel.restartApp.collectAsState()
    var selected by rememberSaveable { mutableStateOf(SettingsSection.Security) }
    var pendingRestore by rememberSaveable { mutableStateOf<Uri?>(null) }
    val listState = rememberLazyListState()
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        pendingRestore = it
    }

    val updateRequest = remember(navController) { navController.currentBackStackEntry?.savedStateHandle }
    val shouldCheck by remember(updateRequest) {
        updateRequest?.getStateFlow("check_update", false) ?: MutableStateFlow(false)
    }.collectAsState()
    fun checkForUpdate() {
        if (!isChecking && downloadProgress == null) {
            viewModel.checkForUpdate(context.applicationContext, "SohailKhan0525", "MyDocuVault")
        }
    }

    // A restore closes Room. Re-enter through the launcher to rebuild its database and unlock state.
    LaunchedEffect(restartApp) {
        if (restartApp) {
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }

    @Suppress("DEPRECATION")
    val version = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }

    val content: @Composable (SettingsSection) -> Unit = { section ->
        when (section) {
            SettingsSection.Security -> SecuritySettings(
                enabled = biometricEnabled,
                onChange = viewModel::setBiometricEnabled,
                onChangePin = { navController.navigate("${NavRoutes.Pin}?mode=change") }
            )
            SettingsSection.Storage -> StorageSettings(storageLocation, viewModel::setStorageLocation)
            SettingsSection.Backup -> BackupSettings(
                isBackingUp, isRestoring, viewModel::createBackup,
                onRestore = { restoreLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }
            )
            SettingsSection.Updates -> UpdateSettings(
                version, isChecking, downloadProgress, onCheck = { checkForUpdate() }
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { padding ->
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(padding).wrapContentWidth().widthIn(max = 1100.dp).fillMaxWidth()
        ) {
            val split = maxWidth >= 800.dp && LocalDensity.current.fontScale <= 1.4f
            LaunchedEffect(shouldCheck, split) {
                if (shouldCheck) {
                    selected = SettingsSection.Updates
                    if (!split) listState.scrollToItem(SettingsSection.Updates.ordinal)
                    updateRequest?.set("check_update", false)
                    checkForUpdate()
                }
            }
            if (split) {
                Row(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Column(Modifier.width(268.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
                        SettingsSection.entries.forEach { section ->
                            NavigationDrawerItem(
                                selected = selected == section,
                                onClick = { selected = section },
                                label = { Text(section.title) },
                                icon = { Icon(section.icon, null) },
                                colors = NavigationDrawerItemDefaults.colors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedContainerColor = MaterialTheme.colorScheme.background
                                )
                            )
                        }
                    }
                    AnimatedContent(
                        targetState = selected,
                        modifier = Modifier.weight(1f),
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "Settings section"
                    ) { section ->
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            SectionHeading(section.title)
                            content(section)
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 660.dp).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)
                ) {
                    SettingsSection.entries.forEach { section ->
                        item(key = section.name) {
                            Column {
                                SectionHeading(section.title)
                                content(section)
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore this backup?") },
            text = {
                Text("This replaces your vault index and private documents with the selected backup. " +
                    "Newer changes may be lost. MyDocuVault will restart when the restore finishes.",
                    Modifier.verticalScroll(rememberScrollState()))
            },
            confirmButton = {
                Button(
                    enabled = !isBackingUp && !isRestoring,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError),
                    onClick = {
                        pendingRestore = null
                        viewModel.restoreBackup(context.applicationContext, uri)
                    }
                ) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } }
        )
    }

    // Keep the settings destination (and its ViewModel) alive while Room is replaced.
    if (isRestoring) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Restoring your vault") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Keep MyDocuVault open. It will restart when your files are ready.")
                }
            },
            confirmButton = {}
        )
    }

    updateInfo?.let { info ->
        val downloading = downloadProgress != null
        AlertDialog(
            onDismissRequest = { if (!downloading) viewModel.clearUpdateInfo() },
            title = { Text("MyDocuVault ${info.versionName}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    downloadProgress?.let { percent ->
                        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("Downloading · $percent%", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(info.notes.ifBlank { "A new version is available." })
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.downloadAndInstall(context.applicationContext, info.apkUrl) },
                    enabled = !downloading) { Text("Download") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::clearUpdateInfo, enabled = !downloading) { Text("Later") }
            }
        )
    }
    error?.let { SettingsMessage("App updates", it, viewModel::clearError) }
    backupMessage?.let { SettingsMessage("Backup and restore", it, viewModel::clearBackupMessage) }
}

@Composable
private fun SectionHeading(title: String) {
    Text(
        title,
        modifier = Modifier.padding(start = 6.dp, top = 20.dp, bottom = 10.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onBackground
    )
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), content = content)
    }
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier,
    busy: Boolean = false,
    trailing: @Composable () -> Unit = {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else trailing()
    }
}

@Composable
private fun SectionNote(note: String) {
    Text(note, modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SecuritySettings(enabled: Boolean, onChange: (Boolean) -> Unit, onChangePin: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val manager = remember(context) { BiometricManager.from(context) }
    var available by remember { mutableStateOf(false) }
    DisposableEffect(owner, manager) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                available = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
                    BiometricManager.BIOMETRIC_SUCCESS
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    SettingsGroup {
        SettingRow(
            Icons.Outlined.Fingerprint, "Biometric unlock",
            if (available) "Use a fingerprint or face to open your vault." else "Biometrics are unavailable on this device.",
            Modifier.toggleable(value = enabled, enabled = available || enabled, role = Role.Switch, onValueChange = onChange)
        ) {
            Switch(checked = enabled, enabled = available || enabled, onCheckedChange = null)
        }
        HorizontalDivider(Modifier.padding(start = 54.dp))
        SettingRow(Icons.Outlined.Lock, "Change PIN", "Choose a new four-digit PIN.",
            Modifier.clickable(role = Role.Button, onClick = onChangePin))
    }
}

@Composable
private fun StorageSettings(current: String, onSelect: (String) -> Unit) {
    val options = listOf(
        UserPreferences.STORAGE_INTERNAL to "Private app storage",
        UserPreferences.STORAGE_DOCUMENTS to "Documents/MyDocuVault",
        UserPreferences.STORAGE_DOWNLOADS to "Download/MyDocuVault"
    )
    SettingsGroup {
        Column(Modifier.selectableGroup()) {
            options.forEach { (key, label) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 54.dp)
                        .selectable(selected = current == key, role = Role.RadioButton, onClick = { onSelect(key) })
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    RadioButton(selected = current == key, onClick = null)
                    Text(label, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
    SectionNote("This location applies to new files and folders. Existing files stay where they are.")
}

@Composable
private fun BackupSettings(backingUp: Boolean, restoring: Boolean, onBackup: () -> Unit, onRestore: () -> Unit) {
    val idle = !backingUp && !restoring
    SettingsGroup {
        SettingRow(Icons.Outlined.Backup, if (backingUp) "Backing up…" else "Back up now",
            "Save a ZIP of your vault index and private documents to app storage.",
            Modifier.clickable(enabled = idle, role = Role.Button, onClick = onBackup), busy = backingUp)
        HorizontalDivider(Modifier.padding(start = 54.dp))
        SettingRow(Icons.Outlined.Restore, if (restoring) "Restoring…" else "Restore from backup",
            "Choose a MyDocuVault ZIP file.",
            Modifier.clickable(enabled = idle, role = Role.Button, onClick = onRestore), busy = restoring)
    }
    SectionNote("Automatic backups run about every eight hours when the battery allows. " +
        "Keep separate copies of files saved in Documents or Downloads.")
}

@Composable
private fun UpdateSettings(version: String, checking: Boolean, progress: Int?, onCheck: () -> Unit) {
    SettingsGroup {
        SettingRow(Icons.Outlined.SystemUpdate, if (checking) "Checking…" else "Check for updates",
            "Installed version · $version",
            Modifier.clickable(enabled = !checking && progress == null, role = Role.Button, onClick = onCheck),
            busy = checking)
        HorizontalDivider(Modifier.padding(start = 54.dp))
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(Icons.Outlined.Notifications, null, Modifier.padding(top = 10.dp), tint = MaterialTheme.colorScheme.primary)
            ReleaseAlertSetting(firstRun = false)
        }
    }
    SectionNote("MyDocuVault by Mohd Zaheer Uddin")
}

@Composable
private fun SettingsMessage(title: String, message: String, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = { Text(message, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = dismiss) { Text("OK") } }
    )
}
