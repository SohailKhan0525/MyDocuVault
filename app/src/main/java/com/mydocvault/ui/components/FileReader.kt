package com.mydocvault.ui.components

import android.widget.Toast
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mydocvault.utils.FileType
import com.mydocvault.utils.openDocumentExternally
import com.mydocvault.utils.openOfficeInLibreOffice
import java.io.File
import com.mydocvault.utils.detectFileExtension
import com.mydocvault.utils.supportsArchivePreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun FileReader(file: File, name: String, storedType: FileType, allowArchive: Boolean = true) {
    val context = LocalContext.current
    val originalType = FileType.fromFileName(name)
    val originalExt = name.substringAfterLast('.', "").lowercase()
    val ext = if (originalType == FileType.OTHER || originalExt == "ts") {
        val detected by produceState<String?>(null, file, originalExt) {
            value = withContext(Dispatchers.IO) { detectFileExtension(file) ?: originalExt }
        }
        detected ?: return ReaderLoading()
    } else originalExt
    val detected = if (ext == originalExt) originalType else FileType.fromFileName("preview.$ext")
    val type = if (detected == FileType.OTHER) storedType else detected
    val table = ext == "csv" || ext == "tsv"
    var office by rememberSaveable(file.path) { mutableStateOf(false) }
    if (office) androidx.activity.compose.BackHandler { office = false }
    val openElsewhere = {
        if (!openDocumentExternally(context, file.path, name)) {
            Toast.makeText(context, "Could not open this file.", Toast.LENGTH_SHORT).show()
        }
    }
    when {
        !file.isFile -> ReaderMessage("This file is no longer available.")
        table && !office -> StructuredFileViewer(file, ext, openElsewhere, onOpenInOffice = { office = true })
        type == FileType.CONTACT || type == FileType.CALENDAR -> StructuredFileViewer(file, ext, openElsewhere)
        type in setOf(FileType.DOCX, FileType.OFFICE, FileType.SPREADSHEET, FileType.PRESENTATION) ||
            ext == "txt" -> WithOfficeReader(openElsewhere) {
            var launched by rememberSaveable(file.path) { mutableStateOf(false) }
            var failed by rememberSaveable(file.path) { mutableStateOf(false) }
            val read = { failed = !openOfficeInLibreOffice(context, file.path, name) }
            val owner = LocalLifecycleOwner.current
            LaunchedEffect(file.path, owner) {
                owner.lifecycle.withResumed {
                    if (!launched) {
                        launched = true
                        read()
                    }
                }
            }
            if (!launched) ReaderLoading()
            else if (failed) ReaderMessage("The office reader could not open this file.", "Choose another app", openElsewhere)
            else ReaderMessage(name, "Read document", read)
        }
        allowArchive && ext == "cbz" -> ComicReader(file, openElsewhere)
        ext == "epub" -> EpubReader(file, openElsewhere)
        ext in setOf("ttf", "otf", "ttc") -> FontSpecimen(file, openElsewhere)
        ext in setOf("sqlite", "sqlite3", "db", "db3", "s3db", "sl3", "gpkg") -> DatabaseIndex(file, openElsewhere)
        type == FileType.IMAGE -> ZoomableImage(file.path, name, openElsewhere)
        type == FileType.PDF -> PdfViewer(file.path, openElsewhere)
        type == FileType.VIDEO || type == FileType.AUDIO -> MediaFileViewer(file.path, openElsewhere)
        allowArchive && supportsArchivePreview(ext) -> ArchiveFileViewer(file.path,
            if (ext == originalExt) name else "$name.$ext", openElsewhere)
        type == FileType.TEXT || type == FileType.CODE || ext == "fb2" -> SourceReader(file, ext, openElsewhere)
        else -> ReaderMessage("Open $name with a compatible app on this device.", "Open with…", openElsewhere)
    }
}

@Composable
internal fun ReaderLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
internal fun ReaderMessage(message: String, label: String? = null, onClick: () -> Unit = {}) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (label != null) {
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onClick) { Text(label) }
        }
    }
}
