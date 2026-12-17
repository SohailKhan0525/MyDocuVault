package com.mydocvault.ui.components

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mydocvault.utils.ARCHIVE_PREVIEW_BYTES
import com.mydocvault.utils.ArchiveIndex
import com.mydocvault.utils.ArchiveLimitExceeded
import com.mydocvault.utils.ArchiveMember
import com.mydocvault.utils.FileType
import com.mydocvault.utils.previewArchiveMember
import com.mydocvault.utils.readArchiveIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ArchiveFileViewer(filePath: String, name: String = File(filePath).name, openElsewhere: () -> Unit = {}) {
    val archive = remember(filePath) { File(filePath) }
    var index by remember(filePath, name) { mutableStateOf<ArchiveIndex?>(null) }
    var error by remember(filePath, name) { mutableStateOf<String?>(null) }
    LaunchedEffect(filePath, name) {
        try {
            index = withContext(Dispatchers.IO) { readArchiveIndex(archive, name) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: ArchiveLimitExceeded) {
            error = "This archive is too large to scan on this device."
        } catch (_: Exception) {
            error = "Couldn’t read this archive. It may be encrypted or damaged."
        }
    }
    val contents = index
    when {
        error != null -> ReaderMessage(error.orEmpty(), "Open archive with…", openElsewhere)
        contents == null -> ReaderLoading()
        contents.entries.isEmpty() && contents.incomplete ->
            ReaderMessage("No entries could be listed.", "Open archive with…", openElsewhere)
        contents.entries.isEmpty() -> ReaderMessage("This archive is empty.")
        else -> key(filePath, name) { ArchiveBrowser(archive, name, contents, openElsewhere) }
    }
}

@Composable
private fun ArchiveBrowser(archive: File, name: String, contents: ArchiveIndex, openElsewhere: () -> Unit) {
    var folder by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableIntStateOf(-1) }
    val current = contents.entries.firstOrNull { it.index == selected }
    val rows = remember(contents, folder, filter) { contents.children(folder, filter) }
    val scroll = rememberLazyListState()
    LaunchedEffect(folder, filter) { scroll.scrollToItem(0) }
    fun up() {
        when {
            current != null -> selected = -1
            filter.isNotEmpty() -> filter = ""
            else -> folder = folder.substringBeforeLast('/', "")
        }
    }
    BackHandler(enabled = current != null || filter.isNotEmpty() || folder.isNotEmpty()) { up() }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (current != null || folder.isNotEmpty()) {
                IconButton(onClick = { up() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back in archive") }
            }
            Text(
                current?.name ?: folder.ifEmpty { "Archive contents" },
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (current == null) {
                Text(
                    if (rows.size == 1) "1 item" else "${rows.size} items",
                    Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (current != null) {
            key(current.index) { MemberPreview(archive, name, current, openElsewhere) }
            return@Column
        }
        OutlinedTextField(
            value = filter, onValueChange = { filter = it }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            singleLine = true, shape = MaterialTheme.shapes.large,
            label = { Text(if (folder.isEmpty()) "Search archive" else "Search this folder") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (filter.isNotEmpty()) IconButton(onClick = { filter = "" }) { Icon(Icons.Default.Close, "Clear search") }
            }
        )
        LazyColumn(state = scroll, contentPadding = PaddingValues(vertical = 8.dp)) {
            if (contents.incomplete) item {
                Text(
                    "Showing a partial list. Some entries exceed the scan limits or have invalid paths.",
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall
                )
                TextButton(onClick = openElsewhere, modifier = Modifier.padding(start = 8.dp)) { Text("Open archive with…") }
            }
            if (rows.isEmpty()) item {
                Text(if (filter.isBlank()) "This folder is empty." else "No matching entries.", Modifier.padding(20.dp))
            }
            items(rows, key = { if (it.directory) "folder-${it.path}-${it.index}" else "entry-${it.index}" }) { row ->
                ListItem(
                    modifier = Modifier.clickable {
                        if (row.directory) {
                            folder = row.path
                            filter = ""
                        } else selected = row.index
                    },
                    leadingContent = {
                        Icon(
                            if (row.directory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                            contentDescription = if (row.directory) "Folder" else null,
                            tint = if (row.directory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    headlineContent = { Text(row.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = if (!row.directory || filter.isNotBlank()) {
                        {
                            val size = if (row.size >= 0) Formatter.formatShortFileSize(LocalContext.current, row.size) else "Compressed file"
                            val path = row.path.substringBeforeLast('/', "")
                            val label = if (row.directory) "Folder" else size
                            Text(if (filter.isNotBlank() && path.isNotEmpty()) "$path · $label" else label,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    } else null,
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) }
                )
            }
        }
    }
}

@Composable
private fun MemberPreview(archive: File, name: String, member: ArchiveMember, openElsewhere: () -> Unit) {
    val cache = LocalContext.current.cacheDir
    val type = FileType.fromFileName(member.name)
    if (type == FileType.ARCHIVE || member.name.endsWith(".cbz", ignoreCase = true)) {
        ReaderMessage("Use an archive app to open this entry.", "Open archive with…", openElsewhere)
        return
    }
    var preview by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(archive, member) {
        var temporary: File? = null
        try {
            withContext(Dispatchers.IO) {
                temporary = previewArchiveMember(archive, name, member, cache)
            }
            preview = temporary
            awaitCancellation()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: ArchiveLimitExceeded) {
            error = "Archive previews are limited to ${ARCHIVE_PREVIEW_BYTES / (1024 * 1024)} MiB per file and a short scan."
        } catch (_: Exception) {
            error = "Couldn’t open this entry. It may be encrypted or use unsupported compression."
        } finally {
            temporary?.delete()
        }
    }
    val file = preview
    when {
        error != null -> ReaderMessage(error.orEmpty(), "Open archive with…", openElsewhere)
        file == null -> ReaderLoading()
        else -> FileReader(file, member.name, type, allowArchive = false)
    }
}
