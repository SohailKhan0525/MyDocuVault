package com.mydocvault.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun StructuredFileViewer(
    file: File,
    extension: String,
    onOpenElsewhere: () -> Unit,
    onOpenInOffice: (() -> Unit)? = null
) {
    key(file, extension) {
        val result by produceState<Result<StructuredPreview>?>(null) {
            value = try {
                Result.success(withContext(Dispatchers.IO) { readStructuredPreview(file, extension) })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
        }
        when (val preview = result?.getOrNull()) {
            null -> if (result == null) ReaderLoading() else ReaderMessage(
                "No readable entries found.",
                if (onOpenInOffice != null) "Open in LibreOffice" else "Choose another app",
                onOpenInOffice ?: onOpenElsewhere
            )
            is StructuredPreview.Table -> TablePreview(preview, onOpenInOffice ?: onOpenElsewhere, onOpenInOffice != null)
            is StructuredPreview.Directory -> DirectoryPreview(preview, onOpenElsewhere)
        }
    }
}

private fun columnName(index: Int): String = if (index < 26) ('A' + index).toString() else "A" + ('A' + index - 26)

@Composable
private fun TablePreview(table: StructuredPreview.Table, onOpen: () -> Unit, office: Boolean) {
    val columns = remember(table) { table.rows.maxOf { it.size } }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val label = if (table.partial) "Partial preview" else if (table.rows.size == 1) "1 row" else "${table.rows.size} rows"
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = onOpen, modifier = Modifier.widthIn(max = 188.dp)) {
                Text(if (office) "Open in LibreOffice" else "Choose another app")
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val gutter = 60.dp
            val cellWidth = maxOf(144.dp, (maxWidth - gutter) / columns.toFloat())
            val width = gutter + cellWidth * columns.toFloat()
            Column(Modifier.horizontalScroll(rememberScrollState()).width(width)) {
                Row(Modifier.fillMaxWidth().background(colors.secondaryContainer).padding(vertical = 10.dp)) {
                    Spacer(Modifier.width(gutter))
                    repeat(columns) { index ->
                        Text(columnName(index), Modifier.width(cellWidth).padding(horizontal = 12.dp),
                            style = MaterialTheme.typography.labelLarge, color = colors.onSecondaryContainer)
                    }
                }
                LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                    itemsIndexed(table.rows) { index, values ->
                        Row(
                            Modifier.fillMaxWidth().clickable(onClickLabel = "Read row ${index + 1}") { selected = index }
                                .heightIn(min = 48.dp).padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${index + 1}", Modifier.width(gutter).padding(start = 12.dp),
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                            values.forEach { value ->
                                Text(value, Modifier.width(cellWidth).padding(horizontal = 12.dp),
                                    maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        HorizontalDivider(color = colors.outlineVariant)
                    }
                }
            }
        }
    }
    selected?.takeIf { it in table.rows.indices }?.let { row ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text("Row ${row + 1}") },
            text = {
                LazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    itemsIndexed(table.rows[row]) { index, value ->
                        Field("Column ${columnName(index)}", value.ifEmpty { "Empty" })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text("Done") } }
        )
    }
}

@Composable
private fun DirectoryPreview(directory: StructuredPreview.Directory, onOpenElsewhere: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                val count = directory.records.size
                val label = if (directory.contacts) {
                    if (count == 1) "1 contact" else "$count contacts"
                } else {
                    if (count == 1) "1 calendar entry" else "$count calendar entries"
                }
                Text(if (directory.partial) "Partial preview · $label" else label,
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(directory.records) { record ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(record.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                    record.fields.forEach { (label, value) -> Field(label, value) }
                    HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            item { OutlinedButton(onClick = onOpenElsewhere) { Text("Choose another app") } }
        }
    }
}

@Composable
private fun Field(label: String, value: String) {
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodyLarge) }
    }
}
