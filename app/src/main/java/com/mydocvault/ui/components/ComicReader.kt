package com.mydocvault.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

private val number = Regex("[0-9]+")
private val comicPages = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif")

@Composable
internal fun ComicReader(file: File, openElsewhere: () -> Unit) {
    val index by produceState<List<String>?>(null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ZipFile(file).use { zip ->
                    require(zip.size() <= 5000)
                    zip.entries().asSequence().filter { !it.isDirectory && !it.name.startsWith("__MACOSX/") &&
                        it.name.substringAfterLast('.').lowercase() in comicPages }
                        .map { it.name }
                        .sortedBy { path -> number.replace(path.lowercase()) { it.value.padStart(12, '0') } }.toList()
                }
            }.getOrDefault(emptyList())
        }
    }
    val pages = index ?: return ReaderLoading()
    if (pages.isEmpty()) return ReaderMessage("No readable comic pages found.", "Open with…", openElsewhere)
    var page by rememberSaveable(file.path, pages.size) { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val selectedPage = pages[page.coerceIn(pages.indices)]
            key(file, selectedPage) {
                val image by produceState<Result<android.graphics.Bitmap>?>(null) {
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            ZipFile(file).use { zip ->
                                val entry = requireNotNull(zip.getEntry(selectedPage))
                                require(entry.size in 1..16_777_216L)
                                val bytes = ByteArray(entry.size.toInt())
                                zip.getInputStream(entry).use { java.io.DataInputStream(it).readFully(bytes) }
                                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                                require(options.outWidth > 0 && options.outHeight > 0)
                                options.inJustDecodeBounds = false
                                while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 2560) {
                                    options.inSampleSize = options.inSampleSize * 2
                                }
                                requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
                            }
                        }
                    }
                }
                val bitmap = image?.getOrNull()
                when {
                    image == null -> ReaderLoading()
                    bitmap == null -> ReaderMessage("Couldn’t display this page.", "Open with…", openElsewhere)
                    else -> Image(bitmap.asImageBitmap(), "Page ${page + 1}", Modifier.fillMaxSize())
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton({ page-- }, enabled = page > 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous page") }
            Text("${page + 1} of ${pages.size}")
            IconButton({ page++ }, enabled = page < pages.lastIndex) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next page") }
        }
    }
}
