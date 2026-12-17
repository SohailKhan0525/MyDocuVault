package com.mydocvault.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mydocvault.data.entity.DocumentEntity
import com.mydocvault.data.entity.FolderEntity
import com.mydocvault.utils.FileType
import java.text.DateFormat
import java.util.Date

internal fun DocumentEntity.libraryGroup(): String {
    val type = FileType.fromFileName(name).let { if (it == FileType.OTHER) FileType.fromRaw(fileType) else it }
    return when (type) {
        FileType.PDF -> "PDFs"
        FileType.IMAGE -> "Images"
        FileType.SPREADSHEET -> "Tables"
        FileType.PRESENTATION -> "Slides"
        FileType.DOCX, FileType.OFFICE -> "Documents"
        FileType.ARCHIVE -> "Archives"
        FileType.AUDIO -> "Audio"
        FileType.VIDEO -> "Video"
        FileType.EBOOK -> "Books"
        FileType.CODE -> "Code"
        FileType.TEXT -> "Text"
        FileType.DATABASE -> "Databases"
        FileType.FONT -> "Fonts"
        FileType.CONTACT -> "Contacts"
        FileType.CALENDAR -> "Calendars"
        else -> "Other"
    }
}

@Composable
internal fun VaultDocumentRow(doc: DocumentEntity, starred: Boolean, folder: String?,
    onOpen: () -> Unit, toggleStar: () -> Unit, rename: () -> Unit, delete: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val (icon, tint) = when (doc.libraryGroup()) {
        "PDFs" -> Icons.Default.PictureAsPdf to colors.error
        "Images" -> Icons.Default.Image to colors.secondary
        "Tables", "Databases" -> Icons.Default.TableChart to colors.secondary
        "Slides" -> Icons.Default.Slideshow to colors.tertiary
        "Books" -> Icons.Default.MenuBook to colors.tertiary
        "Archives" -> Icons.Default.FolderZip to colors.tertiary
        "Video" -> Icons.Default.Movie to colors.primary
        "Audio" -> Icons.Default.MusicNote to colors.secondary
        "Code" -> Icons.Default.Code to colors.secondary
        "Contacts" -> Icons.Default.Contacts to colors.primary
        "Calendars" -> Icons.Default.CalendarToday to colors.primary
        "Fonts" -> Icons.Default.TextFields to colors.secondary
        else -> Icons.Default.Description to colors.primary
    }
    val date = remember(doc.updatedAt) { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(doc.updatedAt)) }
    val metadata = listOfNotNull(folder, date, doc.notes?.takeIf(String::isNotBlank)).joinToString("  ·  ")
    EntryRow(doc.name, metadata, icon, tint, onOpen, rename, delete) {
        val scale by animateFloatAsState(if (starred) 1.12f else 1f, label = "Star size")
        val color by animateColorAsState(if (starred) colors.tertiary else colors.onSurfaceVariant, label = "Star color")
        IconToggleButton(starred, { toggleStar() }) {
            Icon(if (starred) Icons.Default.Star else Icons.Outlined.StarOutline,
                if (starred) "Unstar ${doc.name}" else "Star ${doc.name}", Modifier.scale(scale), tint = color)
        }
    }
}

@Composable
internal fun VaultFolderRow(folder: FolderEntity, parent: String?, onOpen: () -> Unit, rename: () -> Unit, delete: () -> Unit) {
    EntryRow(folder.name, parent, Icons.Default.Folder, MaterialTheme.colorScheme.tertiary, onOpen, rename, delete) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun EntryRow(name: String, detail: String?, icon: ImageVector, tint: Color, open: () -> Unit,
    rename: () -> Unit, delete: () -> Unit, trailing: @Composable () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val swipe = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
        if (value == SwipeToDismissBoxValue.EndToStart) delete()
        false
    })
    SwipeToDismissBox(state = swipe, enableDismissFromStartToEnd = false, backgroundContent = {
        Box(Modifier.fillMaxSize().padding(end = 18.dp), contentAlignment = Alignment.CenterEnd) {
            Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
        }
    }, modifier = Modifier.padding(bottom = 4.dp)) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
            Row(Modifier.heightIn(min = 68.dp).padding(start = 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).combinedClickable(onClick = open, onLongClick = rename, onLongClickLabel = "Rename")
                    .heightIn(min = 60.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = RoundedCornerShape(12.dp), color = tint.copy(alpha = 0.1f)) {
                        Icon(icon, null, Modifier.padding(9.dp).size(23.dp), tint = tint)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        if (!detail.isNullOrBlank()) Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                trailing()
                Box {
                    IconButton(onClick = { expanded = true }) { Icon(Icons.Default.MoreVert, "Actions for $name") }
                    DropdownMenu(expanded, { expanded = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = { expanded = false; rename() })
                        DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Default.Delete, null) },
                            onClick = { expanded = false; delete() })
                    }
                }
            }
        }
    }
}

@Composable
internal fun SectionHeading(title: String, count: Int, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$title · $count", modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleMedium)
        action()
    }
}

@Composable
internal fun LibraryActions(busy: String?, create: () -> Unit, add: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val button = Modifier.weight(1f).heightIn(min = 52.dp)
            val showIcons = LocalDensity.current.fontScale <= 1.15f
            OutlinedButton(onClick = create, modifier = button, contentPadding = PaddingValues(8.dp)) {
                if (showIcons) Icon(Icons.Default.CreateNewFolder, null, Modifier.padding(end = 7.dp).size(19.dp))
                Text("New folder")
            }
            Button(onClick = add, enabled = busy == null, modifier = button, contentPadding = PaddingValues(8.dp)) {
                if (showIcons && busy == null) Icon(Icons.Default.Add, null, Modifier.padding(end = 6.dp).size(20.dp))
                Text(busy ?: "Add files", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }
}
