package com.mydocvault

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.mydocvault.utils.getDocumentDisplayName
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mydocvault.data.entity.FolderEntity
import com.mydocvault.ui.theme.MyDocVaultTheme
import com.mydocvault.viewmodel.ImportViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class ImportActivity : ComponentActivity() {

    private val viewModel: ImportViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        if (savedInstanceState == null || viewModel.items.value.isEmpty()) handleIntent(intent)
        
        setContent {
            MyDocVaultTheme(darkTheme = isSystemInDarkTheme()) {
                ImportScreen(viewModel, onFinish = { finish() })
            }
        }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val uris = mutableListOf<Uri>()

        if (intent.action == Intent.ACTION_VIEW) {
            val uri = intent.data
            if (uri != null) uris.add(uri)
        } else if (intent.action == Intent.ACTION_SEND) {
            val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            if (uri != null) uris.add(uri)
        } else if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val uriList = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
            if (uriList != null) uris.addAll(uriList)
        }

        if (uris.isEmpty()) {
            val clip = intent.clipData
            if (clip != null) for (index in 0 until clip.itemCount) clip.getItemAt(index).uri?.let(uris::add)
        }
        uris.removeAll { it.scheme != "content" || it.authority?.substringAfterLast('@') == "$packageName.fileprovider" }
        if (uris.isEmpty()) {
            Toast.makeText(this, "No files to open or import", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        viewModel.setItems(
            uris = uris,
            nameResolver = { uri -> getDocumentDisplayName(this, uri) },
            mimeResolver = { uri -> runCatching { contentResolver.getType(uri) }.getOrNull() ?: "*/*" }
        )
    }


}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(viewModel: ImportViewModel, onFinish: () -> Unit) {
    val items by viewModel.items.collectAsState()
    val folders by viewModel.folders.collectAsState()
    val selectedFolder by viewModel.selectedFolder.collectAsState()
    val isImporting by viewModel.isImporting.collectAsState()
    val importComplete by viewModel.importComplete.collectAsState()
    val importError by viewModel.importError.collectAsState()
    val lastDocId by viewModel.lastImportedDocId.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(importError) {
        importError?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
        }
    }

    if (importComplete) {
        LaunchedEffect(Unit) {
            if (lastDocId != null) {
                val intent = Intent(context, MainActivity::class.java).apply {
                    putExtra("open_document_id", lastDocId)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                context.startActivity(intent)
            }
            onFinish()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Save to vault", style = MaterialTheme.typography.headlineSmall) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            BottomAppBar(containerColor = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onFinish) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { viewModel.importFiles() },
                        enabled = !isImporting && items.isNotEmpty() && items.none { it.isUnsupported }
                    ) {
                        Text(if (isImporting) "Opening…" else "Save & Open")
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding).wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(16.dp))
                FolderSelector(
                    folders = folders,
                    selectedFolder = selectedFolder,
                    onFolderSelected = { viewModel.selectFolder(it) },
                    onCreateFolder = { viewModel.createFolder(it) }
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text("Files to save", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
            }
            
            itemsIndexed(items) { index, item ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Original: ${item.originalName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = item.baseName,
                            onValueChange = { viewModel.updateItemName(index, it) },
                            label = { Text("Document Name") },
                            isError = item.isUnsupported,
                            supportingText = if (item.isUnsupported) {
                                { Text("Unsupported file type. Cannot open.", color = MaterialTheme.colorScheme.error) }
                            } else null,
                            trailingIcon = {
                                if (item.extension.isNotEmpty()) {
                                    Text(
                                        text = ".${item.extension}",
                                        modifier = Modifier.padding(end = 16.dp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = item.notes,
                            onValueChange = { viewModel.updateItemNotes(index, it) },
                            label = { Text("Notes (Optional)") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2
                        )
                    }
                }
            }
            
            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderSelector(
    folders: List<FolderEntity>,
    selectedFolder: FolderEntity?,
    onFolderSelected: (FolderEntity?) -> Unit,
    onCreateFolder: (String) -> Unit = {}
) {
    var expanded by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded }
    ) {
        OutlinedTextField(
            value = selectedFolder?.name ?: "Root Directory",
            onValueChange = {},
            readOnly = true,
            label = { Text("Destination Vault Folder") },
            trailingIcon = {
                Icon(
                    imageVector = if (expanded) Icons.Filled.ArrowDropUp else Icons.Filled.ArrowDropDown,
                    contentDescription = null
                )
            },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            DropdownMenuItem(
                text = { Text("Root Directory") },
                onClick = {
                    onFolderSelected(null)
                    expanded = false
                }
            )
            folders.forEach { folder ->
                DropdownMenuItem(
                    text = { Text(folder.name) },
                    onClick = {
                        onFolderSelected(folder)
                        expanded = false
                    }
                )
            }
            DropdownMenuItem(
                text = { Text("+ Create New Folder…", color = MaterialTheme.colorScheme.primary) },
                onClick = {
                    expanded = false
                    showCreateDialog = true
                }
            )
        }
    }

    if (showCreateDialog) {
        com.mydocvault.ui.components.RenameDialog(
            title = "Create New Folder",
            initial = "",
            onConfirm = { name ->
                if (name.isNotBlank()) {
                    onCreateFolder(name.trim())
                }
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }
}
