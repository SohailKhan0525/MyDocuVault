package com.mydocvault.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun EpubReader(file: File, onOpen: () -> Unit) {
    var pages by remember(file) { mutableStateOf<List<BookChapter>>(emptyList()) }
    var index by rememberSaveable(file.path) { mutableIntStateOf(0) }
    var contentsOpen by rememberSaveable(file.path) { mutableStateOf(false) }
    var failed by remember(file, index) { mutableStateOf(false) }
    var html by remember(file, index) { mutableStateOf<String?>(null) }
    LaunchedEffect(file, index) {
        try {
            val spine = pages.ifEmpty { withContext(Dispatchers.IO) { chapters(file) } }
            pages = spine
            if (index !in spine.indices) {
                index = 0
                return@LaunchedEffect
            }
            html = withContext(Dispatchers.IO) { chapterHtml(file, spine[index].path) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        }
    }
    if (pages.isEmpty() || index !in pages.indices) {
        if (failed) ReaderMessage("This book could not be displayed.", "Choose another app", onOpen)
        else ReaderLoading()
        return
    }
    if (contentsOpen) {
        AlertDialog(
            onDismissRequest = { contentsOpen = false },
            title = { Text("Contents") },
            text = {
                LazyColumn(Modifier.heightIn(max = 440.dp), state = rememberLazyListState(index)) {
                    itemsIndexed(pages) { position, chapter ->
                        val selected = position == index
                        Text(
                            chapter.label.ifBlank { "Chapter ${position + 1}" },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(selected, role = Role.RadioButton) {
                                    index = position
                                    contentsOpen = false
                                }.padding(vertical = 12.dp),
                            style = if (selected) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { contentsOpen = false }) { Text("Close") } }
        )
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            ReadingPane(
                html = html,
                label = pages[index].label.ifBlank { "Chapter ${index + 1}" },
                book = file,
                onContents = { contentsOpen = true }
            )
            if (failed) {
                ReaderMessage("This chapter could not be displayed.", "Choose another app", onOpen)
            } else if (html == null) {
                ReaderLoading()
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(enabled = index > 0, onClick = { index-- }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous chapter")
            }
            TextButton(onClick = { contentsOpen = true }) {
                Text("${index + 1} / ${pages.size}", style = MaterialTheme.typography.labelLarge)
            }
            IconButton(enabled = index < pages.lastIndex, onClick = { index++ }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next chapter")
            }
        }
    }
}
