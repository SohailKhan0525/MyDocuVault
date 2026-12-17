package com.mydocvault.ui.components

import android.net.Uri
import android.os.Build
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.SvgDecoder
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val MAX_ZOOM = 6f
private const val MAX_SVG_BYTES = 4L * 1024 * 1024

@Composable
fun ZoomableImage(path: String, name: String = File(path).name, onOpenElsewhere: (() -> Unit)? = null) {
    val context = LocalContext.current
    val request = remember(context, path, name) {
        val source = if (path.startsWith("content://") || path.startsWith("file://")) Uri.parse(path) else File(path)
        ImageRequest.Builder(context)
            .data(source)
            .networkCachePolicy(CachePolicy.DISABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            .memoryCachePolicy(CachePolicy.DISABLED)
            // Retain detail for zooming while bounding the decoded raster on large scans.
            .scale(Scale.FIT)
            .size(2560)
            .precision(Precision.INEXACT)
            .decoderFactory { result, options, loader ->
                when {
                    name.endsWith(".svg", ignoreCase = true) -> {
                        // AndroidSVG uses a local parser and no external resource resolver.
                        // Check a bounded peek so the decoder still receives the original bytes.
                        val input = result.source.source().peek()
                        require(!input.request(MAX_SVG_BYTES + 1))
                        val xml = input.readUtf8()
                        require('\u0000' !in xml && !xml.contains("<!DOCTYPE", ignoreCase = true))
                        require(xml.contains("<svg", ignoreCase = true) && !xml.contains("data:image", ignoreCase = true))
                        SvgDecoder(result.source, options)
                    }
                    Build.VERSION.SDK_INT >= 28 -> ImageDecoderDecoder.Factory().create(result, options, loader)
                    else -> GifDecoder.Factory().create(result, options, loader)?.also {
                        // Android 8's Movie decoder allocates at the full logical GIF size.
                        val header = result.source.source().peek()
                        header.skip(6)
                        val width = header.readShortLe().toInt() and 0xffff
                        val height = header.readShortLe().toInt() and 0xffff
                        require(width.toLong() * height <= 4_000_000)
                    }
                }
            }
            .build()
    }

    var state by remember(request) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }
    val drawable = (state as? AsyncImagePainter.State.Success)?.result?.drawable
    val scope = rememberCoroutineScope()
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val zoom = remember(drawable, viewport) {
        ImageTransform(viewport, drawable?.intrinsicWidth ?: 0, drawable?.intrinsicHeight ?: 0)
    }
    DisposableEffect(zoom) { onDispose { zoom.animation?.cancel() } }
    fun stepTo(scale: Float, focus: Offset = zoom.center) {
        zoom.animation?.cancel()
        zoom.animation = scope.launch {
            animate(zoom.scale, scale.coerceIn(1f, MAX_ZOOM), animationSpec = tween(180)) { value, _ ->
                zoom.move(value, focus, Offset.Zero)
            }
        }
    }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged { viewport = it },
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = request,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                onState = { state = it },
                modifier = Modifier.fillMaxSize()
                    .pointerInput(zoom) {
                        detectTapGestures(onDoubleTap = { stepTo(if (zoom.scale > 1f) 1f else 2.5f, it) })
                    }
                    .pointerInput(zoom) {
                        detectTransformGestures { focus, pan, factor, _ ->
                            zoom.animation?.cancel()
                            zoom.move(zoom.scale * factor, focus, pan)
                        }
                    }
                    .graphicsLayer {
                        scaleX = zoom.scale
                        scaleY = zoom.scale
                        translationX = zoom.translation.x
                        translationY = zoom.translation.y
                    }
            )
            when (state) {
                is AsyncImagePainter.State.Error -> ReaderMessage(
                    "This image couldn’t be displayed.",
                    if (onOpenElsewhere == null) null else "Choose another app",
                    onOpenElsewhere ?: {}
                )
                is AsyncImagePainter.State.Success -> Unit
                else -> ReaderLoading()
            }
        }
        if (drawable != null) {
            Surface(
                modifier = Modifier.padding(vertical = 8.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 3.dp
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(enabled = zoom.scale > 1f, onClick = { stepTo(zoom.scale / 1.5f) }) {
                        Icon(Icons.Default.Remove, "Zoom out")
                    }
                    val percentage = (zoom.scale * 100).roundToInt()
                    TextButton(
                        onClick = { stepTo(1f) },
                        modifier = Modifier.semantics { contentDescription = "Reset zoom" }
                    ) { Text("$percentage%") }
                    IconButton(enabled = zoom.scale < MAX_ZOOM, onClick = { stepTo(zoom.scale * 1.5f) }) {
                        Icon(Icons.Default.Add, "Zoom in")
                    }
                }
            }
        }
    }
}

private class ImageTransform(viewport: IntSize, width: Int, height: Int) {
    val center = Offset(viewport.width / 2f, viewport.height / 2f)
    private val fittedHalfSize = if (width > 0 && height > 0) {
        val ratio = minOf(center.x / width, center.y / height)
        Offset(width * ratio, height * ratio)
    } else center

    var animation: Job? = null
    var scale by mutableFloatStateOf(1f)
    var translation by mutableStateOf(Offset.Zero)

    fun move(requested: Float, focus: Offset, pan: Offset) {
        val next = requested.coerceIn(1f, MAX_ZOOM)
        // Keep the point between the fingers stationary while changing scale.
        val offset = translation + (focus - center - translation) * (1f - next / scale) + pan
        val maxX = (fittedHalfSize.x * next - center.x).coerceAtLeast(0f)
        val maxY = (fittedHalfSize.y * next - center.y).coerceAtLeast(0f)
        translation = if (next == 1f) Offset.Zero else Offset(
            offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY)
        )
        scale = next
    }
}
