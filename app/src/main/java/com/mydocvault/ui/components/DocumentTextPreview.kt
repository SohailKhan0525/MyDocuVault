package com.mydocvault.ui.components

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
internal fun SourceReader(file: File, extension: String, onOpen: () -> Unit) {
    var document by remember(file, extension) { mutableStateOf<ReadingContent?>(null) }
    var failed by remember(file, extension) { mutableStateOf(false) }
    LaunchedEffect(file, extension) {
        try {
            document = withContext(Dispatchers.IO) { readDocument(file, extension) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        } catch (_: StackOverflowError) {
            // CommonMark can recurse too deeply when rendering pathological nesting.
            failed = true
        }
    }
    val content = document
    when {
        failed -> ReaderMessage("This file is too large or uses an unsupported encoding.", "Choose another app", onOpen)
        content == null -> ReaderLoading()
        content.source.isEmpty() -> ReaderMessage("This file is empty.")
        else -> {
            var showSource by rememberSaveable(file.path) { mutableStateOf(false) }
            val formatted = content.article != null && !showSource
            ReadingPane(
                html = if (formatted) content.article else null,
                source = if (formatted) null else content.source,
                label = if (formatted) "Reading view" else extension.uppercase().ifBlank { "Source" },
                onToggleSource = if (content.article != null) ({ showSource = !showSource }) else null
            )
        }
    }
}

private const val SOURCE_URL = "file:///android_asset/source/index.html"

@Composable
internal fun ReadingPane(
    html: String?,
    label: String,
    source: String? = null,
    book: File? = null,
    onToggleSource: (() -> Unit)? = null,
    onContents: (() -> Unit)? = null
) {
    var browser by remember { mutableStateOf<WebView?>(null) }
    var search by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var active by remember { mutableIntStateOf(0) }
    var matches by remember { mutableIntStateOf(0) }
    var scale by rememberSaveable { mutableIntStateOf(100) }
    val zoom = (scale * LocalDensity.current.fontScale).toInt().coerceIn(70, 350)
    val focus = remember { FocusRequester() }
    LaunchedEffect(search) {
        if (search) focus.requestFocus()
    }
    LaunchedEffect(browser, query) {
        active = 0
        matches = 0
        browser?.clearMatches()
        if (query.isNotBlank()) {
            delay(220)
            browser?.findAllAsync(query)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (search) {
                OutlinedTextField(query, { query = it }, singleLine = true,
                    label = { Text(if (book != null) "Find in chapter" else "Find") },
                    modifier = Modifier.weight(1f).focusRequester(focus))
                if (query.isNotBlank()) {
                    Text(if (matches == 0) "0" else "${active + 1}/$matches",
                        style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
                }
                IconButton(enabled = matches > 0, onClick = { browser?.findNext(false) }) {
                    Icon(Icons.Default.KeyboardArrowUp, "Previous match")
                }
                IconButton(enabled = matches > 0, onClick = { browser?.findNext(true) }) {
                    Icon(Icons.Default.KeyboardArrowDown, "Next match")
                }
                IconButton(onClick = { query = ""; search = false }) { Icon(Icons.Default.Close, "Close search") }
            } else {
                if (onContents != null) {
                    IconButton(onClick = onContents) { Icon(Icons.Default.List, "Chapter list") }
                }
                Text(label, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.labelLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (onToggleSource != null) {
                    IconButton(onClick = onToggleSource) {
                        if (html != null) Icon(Icons.Default.Code, "View source")
                        else Icon(Icons.Default.MenuBook, "Show formatted document")
                    }
                }
                IconButton(enabled = scale > 80, onClick = { scale -= 10 }) {
                    Icon(Icons.Default.TextDecrease, "Decrease text size")
                }
                IconButton(enabled = scale < 180, onClick = { scale += 10 }) {
                    Icon(Icons.Default.TextIncrease, "Increase text size")
                }
                IconButton(onClick = { search = true }) { Icon(Icons.Default.Search, "Find") }
            }
        }
        HorizontalDivider()
        if (html == null && source == null) return@Column
        key(html, source) {
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { context ->
                    WebView(context).apply {
                        settings.apply {
                            allowContentAccess = false
                            allowFileAccess = false
                            blockNetworkLoads = true
                            builtInZoomControls = true
                            displayZoomControls = false
                            // Only the bundled source viewer runs JavaScript. All article pages are inert.
                            javaScriptEnabled = source != null
                        }
                        setFindListener { ordinal, count, _ ->
                            active = ordinal
                            matches = count
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

                            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                                if (book == null) return null
                                val uri = request.url
                                val empty = WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(byteArrayOf()))
                                if (uri.host != BOOK_HOST || uri.scheme != "https") return empty
                                val path = uri.path?.removePrefix("/") ?: return empty
                                val mime = when (path.substringAfterLast('.').lowercase()) {
                                    "png" -> "image/png"
                                    "jpg", "jpeg" -> "image/jpeg"
                                    "gif" -> "image/gif"
                                    "webp" -> "image/webp"
                                    else -> return empty
                                }
                                return try {
                                    WebResourceResponse(mime, null, bookImage(book, path).inputStream())
                                } catch (_: Exception) {
                                    empty
                                }
                            }

                            override fun onPageFinished(view: WebView, url: String) {
                                if (source == null) {
                                    browser = view
                                } else if (url == SOURCE_URL) {
                                    // Insert only a quoted string into a text node in the app's own asset.
                                    val quoted = JSONObject.quote(source)
                                    val script = """var e=document.getElementById('source');
                                        e.textContent=$quoted;
                                        e.parentElement.style.whiteSpace='pre-wrap';
                                        e.parentElement.style.overflowWrap='anywhere';
                                        if(e.textContent.length<=131072)hljs.highlightElement(e);"""
                                    view.evaluateJavascript(script) { browser = view }
                                }
                            }
                        }
                        if (source != null) loadUrl(SOURCE_URL)
                        else loadDataWithBaseURL("https://$BOOK_HOST/", html.orEmpty(), "text/html", "utf-8", null)
                    }
                },
                onRelease = { view ->
                    if (browser == view) browser = null
                    view.setFindListener(null)
                    view.stopLoading()
                    view.destroy()
                },
                update = { if (it.settings.textZoom != zoom) it.settings.textZoom = zoom }
            )
        }
    }
}
