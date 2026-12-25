package com.apex.browser.ui.components

import android.graphics.BitmapFactory
import android.net.Uri
import android.view.ViewGroup
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL

/** Dedicated full-screen image, video or audio viewer. */
@Composable
fun MediaViewer(uri: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val lower = uri.substringBefore('?').lowercase()
    val isVideo = lower.endsWith(".mp4") || lower.endsWith(".webm") ||
        lower.endsWith(".m3u8") || lower.endsWith(".mov") || lower.endsWith(".m4v")
    val isAudio = lower.endsWith(".mp3") || lower.endsWith(".m4a") ||
        lower.endsWith(".ogg") || lower.endsWith(".opus") || lower.endsWith(".wav")

    var image by remember(uri) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failed by remember(uri) { mutableStateOf(false) }
    val videoViewRef = remember { mutableStateOf<VideoView?>(null) }

    DisposableEffect(Unit) {
        onDispose { videoViewRef.value?.stopPlayback() }
    }
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }

    val scheme = remember(uri) {
        runCatching { Uri.parse(uri).scheme?.lowercase() }.getOrNull()
    }
    val allowedUri = scheme == "http" || scheme == "https"

    LaunchedEffect(uri, isVideo, isAudio, allowedUri) {
        if (!allowedUri) {
            failed = true
            return@LaunchedEffect
        }
        if (!isVideo && !isAudio) {
            withContext(Dispatchers.IO) {
                runCatching { URL(uri).openStream().use(BitmapFactory::decodeStream) }
                    .onSuccess { image = it }
                    .onFailure { failed = true }
            }
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF050509)),
            contentAlignment = Alignment.Center
        ) {
            when {
                failed -> Text(
                    "This media could not be loaded.",
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(32.dp)
                )

                isVideo -> AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            videoViewRef.value = this
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setVideoURI(Uri.parse(uri))
                            setMediaController(MediaController(ctx).also { it.setAnchorView(this) })
                            setOnPreparedListener { it.start() }
                            setOnErrorListener { _, _, _ ->
                                failed = true
                                true
                            }
                        }
                    }
                )

                isAudio -> AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            videoViewRef.value = this
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setVideoURI(Uri.parse(uri))
                            setMediaController(MediaController(ctx).also { it.setAnchorView(this) })
                            setOnPreparedListener { media ->
                                media.isLooping = false
                                start()
                            }
                            setOnErrorListener { _, _, _ ->
                                failed = true
                                true
                            }
                        }
                    }
                )

                image == null -> CircularProgressIndicator(color = Color.White)

                else -> Image(
                    bitmap = image!!.asImageBitmap(),
                    contentDescription = "Full-screen image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(uri) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(0.5f, 8f)
                                offset = androidx.compose.ui.geometry.Offset(
                                    (offset.x + pan.x).coerceIn(-1400f, 1400f),
                                    (offset.y + pan.y).coerceIn(-1400f, 1400f)
                                )
                            }
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }

            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(46.dp)
                    .background(Color(0x66000000), CircleShape)
            ) {
                Icon(Icons.Default.Close, "Close", tint = Color.White)
            }
        }
    }
}
