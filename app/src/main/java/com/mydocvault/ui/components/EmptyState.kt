package com.mydocvault.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun LibraryEmpty(title: String, body: String, action: String, onClick: () -> Unit) {
    Column(Modifier.padding(horizontal = 8.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onClick) { Text(action) }
    }
}

@Composable
internal fun FirstImport(home: Boolean, enabled: Boolean, files: () -> Unit, gallery: () -> Unit, pdf: () -> Unit) {
    Column(Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 630.dp)
        .fillMaxWidth().padding(top = 24.dp)) {
        Text(if (home) "Start your vault" else "Add to this folder",
            Modifier.padding(start = 6.dp, bottom = 18.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                ImportOptions(files, gallery, pdf, enabled)
            }
        }
    }
}

@Composable
internal fun ImportOptions(files: () -> Unit, gallery: () -> Unit, pdf: () -> Unit, enabled: Boolean = true) {
    ImportAction(Icons.Default.FileOpen, "Import any file", "Pick one or more files from your device", enabled, files)
    HorizontalDivider(Modifier.padding(start = 64.dp), color = MaterialTheme.colorScheme.outlineVariant)
    ImportAction(Icons.Default.PhotoLibrary, "Import from gallery", "Choose photos and screenshots", enabled, gallery)
    HorizontalDivider(Modifier.padding(start = 64.dp), color = MaterialTheme.colorScheme.outlineVariant)
    ImportAction(Icons.Default.PictureAsPdf, "Images to PDF", "Combine pictures into one document", enabled, pdf)
}

@Composable
private fun ImportAction(icon: ImageVector, label: String, description: String, enabled: Boolean, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ink = when (icon) {
        Icons.Default.PhotoLibrary -> colors.secondary
        Icons.Default.PictureAsPdf -> colors.error
        else -> colors.primary
    }
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = action).padding(horizontal = 6.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = RoundedCornerShape(14.dp), color = ink.copy(alpha = 0.1f)) {
            Icon(icon, null, Modifier.padding(10.dp).size(24.dp), tint = ink)
        }
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
    }
}
