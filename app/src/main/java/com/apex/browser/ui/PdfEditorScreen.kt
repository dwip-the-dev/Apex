package com.apex.browser.ui

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private sealed interface PdfAnnotation

private data class StrokeAnnotation(
    val points: List<Pair<Float, Float>>,
    val color: Color,
    val widthFrac: Float
) : PdfAnnotation

private data class TextAnnotation(
    val text: String,
    val xFrac: Float,
    val yFrac: Float,
    val sizeFrac: Float,
    val color: Color,
    val signature: Boolean = false
) : PdfAnnotation

private enum class PdfTool { DRAW, TEXT, SIGN }

private val EditorColors = listOf(
    Color(0xFF17171C),
    Color(0xFF176B4B),
    Color(0xFFB3261E),
    Color(0xFF1A56DB)
)

/**
 * Mini PDF editor: renders pages with the framework PdfRenderer, lets the
 * user draw, add text notes and typed signatures, then flattens everything
 * into a new PDF saved to Downloads.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfEditorScreen(
    filePath: String,
    onClose: () -> Unit,
    onSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val file = remember(filePath) { File(filePath) }
    val renderer = remember(file) {
        runCatching {
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
        }.getOrNull()
    }
    DisposableEffect(file) {
        onDispose { runCatching { renderer?.close() } }
    }

    var annotations by remember { mutableStateOf<Map<Int, List<PdfAnnotation>>>(emptyMap()) }
    var tool by remember { mutableStateOf(PdfTool.DRAW) }
    var color by remember { mutableStateOf(EditorColors[0]) }
    var lastTouchedPage by remember { mutableStateOf(0) }
    var pendingPlacement by remember { mutableStateOf<Pair<Int, Pair<Float, Float>>?>(null) }
    var pendingText by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    fun addAnnotation(page: Int, annotation: PdfAnnotation) {
        val current = annotations[page].orEmpty()
        annotations = annotations + (page to current + annotation)
        lastTouchedPage = page
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = { Text(file.name.ifBlank { "Edit PDF" }, maxLines = 1) },
            actions = {
                TextButton(
                    onClick = {
                        if (renderer != null && !saving) {
                            saving = true
                            scope.launch {
                                try {
                                    val name = withContext(Dispatchers.IO) {
                                        saveEditedPdf(context, file, renderer, annotations)
                                    }
                                    onSaved(name)
                                } catch (t: Throwable) {
                                    saving = false
                                    android.util.Log.w("PdfEditor", "Save failed", t)
                                }
                            }
                        }
                    },
                    enabled = renderer != null && !saving
                ) {
                    Text(if (saving) "Saving…" else "Save")
                }
                IconButton(onClick = onClose) {
                    Text("✕", style = MaterialTheme.typography.titleLarge)
                }
            }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = tool == PdfTool.DRAW,
                onClick = { tool = PdfTool.DRAW },
                label = { Text("Draw") }
            )
            FilterChip(
                selected = tool == PdfTool.TEXT,
                onClick = { tool = PdfTool.TEXT },
                label = { Text("Text") }
            )
            FilterChip(
                selected = tool == PdfTool.SIGN,
                onClick = { tool = PdfTool.SIGN },
                label = { Text("Sign") }
            )
            Spacer(Modifier.width(4.dp))
            EditorColors.forEach { option ->
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(option)
                        .clickable { color = option }
                )
            }
            Spacer(Modifier.width(4.dp))
            TextButton(
                onClick = {
                    val pageAnnotations = annotations[lastTouchedPage].orEmpty()
                    if (pageAnnotations.isNotEmpty()) {
                        annotations = annotations + (lastTouchedPage to pageAnnotations.dropLast(1))
                    }
                }
            ) {
                Text("Undo")
            }
            TextButton(
                onClick = {
                    annotations = annotations - lastTouchedPage
                }
            ) {
                Text("Clear page")
            }
        }

        if (renderer == null) {
            Text(
                "Unable to open this PDF.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp)
            )
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed((0 until renderer.pageCount).toList()) { pageIndex, _ ->
                PdfEditorPage(
                    renderer = renderer,
                    pageIndex = pageIndex,
                    annotations = annotations[pageIndex].orEmpty(),
                    tool = tool,
                    color = color,
                    onStroke = { stroke -> addAnnotation(pageIndex, stroke) },
                    onTapPlace = { frac ->
                        lastTouchedPage = pageIndex
                        pendingPlacement = pageIndex to frac
                        pendingText = ""
                    }
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    pendingPlacement?.let { (page, frac) ->
        AlertDialog(
            onDismissRequest = { pendingPlacement = null },
            title = { Text(if (tool == PdfTool.SIGN) "Signature" else "Text note") },
            text = {
                OutlinedTextField(
                    value = pendingText,
                    onValueChange = { pendingText = it },
                    singleLine = false,
                    label = { Text(if (tool == PdfTool.SIGN) "Your name / signature" else "Note text") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val text = pendingText.trim()
                        if (text.isNotEmpty()) {
                            addAnnotation(
                                page,
                                TextAnnotation(
                                    text = text,
                                    xFrac = frac.first,
                                    yFrac = frac.second,
                                    sizeFrac = if (tool == PdfTool.SIGN) 0.055f else 0.04f,
                                    color = color,
                                    signature = tool == PdfTool.SIGN
                                )
                            )
                        }
                        pendingPlacement = null
                        pendingText = ""
                    },
                    enabled = pendingText.isNotBlank()
                ) {
                    Text("Place")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPlacement = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PdfEditorPage(
    renderer: PdfRenderer,
    pageIndex: Int,
    annotations: List<PdfAnnotation>,
    tool: PdfTool,
    color: Color,
    onStroke: (StrokeAnnotation) -> Unit,
    onTapPlace: (Pair<Float, Float>) -> Unit
) {
    val rendered by produceState<Pair<ImageBitmap, Float>?>(null, pageIndex) {
        value = withContext(Dispatchers.IO) { renderPage(renderer, pageIndex, 1200) }
    }
    val aspect = rendered?.second ?: 0.7071f
    var currentStroke by remember(pageIndex) { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(aspect.coerceAtLeast(0.2f))
        ) {
            rendered?.first?.let { bitmap ->
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds
                )
            }
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(tool, color, pageIndex) {
                        when (tool) {
                            PdfTool.DRAW -> detectDragGestures(
                                onDragStart = { change ->
                                    currentStroke = listOf(
                                        change.position.x / size.width.coerceAtLeast(1) to
                                            change.position.y / size.height.coerceAtLeast(1)
                                    )
                                },
                                onDrag = { change, _ ->
                                    currentStroke = currentStroke + (
                                        change.position.x / size.width.coerceAtLeast(1) to
                                            change.position.y / size.height.coerceAtLeast(1)
                                        )
                                },
                                onDragEnd = {
                                    if (currentStroke.size > 1) {
                                        onStroke(
                                            StrokeAnnotation(
                                                points = currentStroke,
                                                color = color,
                                                widthFrac = 0.006f
                                            )
                                        )
                                    }
                                    currentStroke = emptyList()
                                }
                            )
                            PdfTool.TEXT, PdfTool.SIGN -> detectTapGestures { offset ->
                                onTapPlace(
                                    offset.x / size.width.coerceAtLeast(1) to
                                        offset.y / size.height.coerceAtLeast(1)
                                )
                            }
                        }
                    }
            ) {
                val width = size.width
                val height = size.height
                fun drawStroke(points: List<Pair<Float, Float>>, strokeColor: Color) {
                    for (i in 1 until points.size) {
                        drawLine(
                            color = strokeColor,
                            start = Offset(points[i - 1].first * width, points[i - 1].second * height),
                            end = Offset(points[i].first * width, points[i].second * height),
                            strokeWidth = 0.006f * width,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                        )
                    }
                }
                annotations.forEach { annotation ->
                    when (annotation) {
                        is StrokeAnnotation -> drawStroke(annotation.points, annotation.color)
                        is TextAnnotation -> {
                            drawContext.canvas.nativeCanvas.apply {
                                val paint = Paint().apply {
                                    isAntiAlias = true
                                    color = annotation.color.toArgb()
                                    textSize = annotation.sizeFrac * width
                                    typeface = if (annotation.signature) {
                                        Typeface.create(Typeface.SERIF, Typeface.ITALIC)
                                    } else {
                                        Typeface.DEFAULT
                                    }
                                }
                                drawText(
                                    annotation.text,
                                    annotation.xFrac * width,
                                    annotation.yFrac * height,
                                    paint
                                )
                            }
                        }
                    }
                }
                if (currentStroke.size > 1) drawStroke(currentStroke, color)
            }
        }
    }
}

private fun renderPage(renderer: PdfRenderer, index: Int, targetWidth: Int): Pair<ImageBitmap, Float>? {
    return runCatching {
        synchronized(renderer) {
            val page = renderer.openPage(index)
            try {
                val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                val width = (page.width * scale).toInt().coerceAtLeast(1)
                val height = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.RENDER_MODE_FOR_DISPLAY)
                bitmap.asImageBitmap() to (page.width.toFloat() / page.height.coerceAtLeast(1))
            } finally {
                page.close()
            }
        }
    }.getOrNull()
}

private fun saveEditedPdf(
    context: android.content.Context,
    source: File,
    renderer: PdfRenderer,
    annotations: Map<Int, List<PdfAnnotation>>
): String {
    val outputName = uniqueEditedName(context, source.nameWithoutExtension + "_edited.pdf")
    val document = PdfDocument()
    try {
        for (index in 0 until renderer.pageCount) {
            val page = synchronized(renderer) { renderer.openPage(index) }
            try {
                val info = PdfDocument.PageInfo.Builder(page.width, page.height, index + 1).create()
                val pdfPage = document.startPage(info)
                val canvas = pdfPage.canvas
                // Render inside the already-open page (PdfRenderer allows one).
                val scale = 1600f / page.width.coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(
                    (page.width * scale).toInt().coerceAtLeast(1),
                    (page.height * scale).toInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888
                )
                page.render(bitmap, null, null, PdfRenderer.RENDER_MODE_FOR_DISPLAY)
                canvas.drawBitmap(
                    bitmap,
                    null,
                    RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()),
                    null
                )
                drawAnnotations(canvas, page.width, page.height, annotations[index].orEmpty())
                document.finishPage(pdfPage)
            } finally {
                page.close()
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, outputName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Unable to create PDF in Downloads")
            resolver.openOutputStream(uri)?.use { out -> document.writeTo(out) }
            val done = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: context.filesDir
            val target = File(dir, outputName)
            target.outputStream().use { out -> document.writeTo(out) }
        }
        return outputName
    } finally {
        document.close()
    }
}

private fun drawAnnotations(
    canvas: android.graphics.Canvas,
    pageWidth: Int,
    pageHeight: Int,
    annotations: List<PdfAnnotation>
) {
    annotations.forEach { annotation ->
        when (annotation) {
            is StrokeAnnotation -> {
                val paint = Paint().apply {
                    isAntiAlias = true
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    color = annotation.color.toArgb()
                    strokeWidth = (annotation.widthFrac * pageWidth).coerceAtLeast(2f)
                }
                val path = android.graphics.Path()
                annotation.points.forEachIndexed { i, point ->
                    val x = point.first * pageWidth
                    val y = point.second * pageHeight
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                if (annotation.points.size > 1) canvas.drawPath(path, paint)
            }
            is TextAnnotation -> {
                val paint = Paint().apply {
                    isAntiAlias = true
                    color = annotation.color.toArgb()
                    textSize = annotation.sizeFrac * pageWidth
                    typeface = if (annotation.signature) {
                        Typeface.create(Typeface.SERIF, Typeface.ITALIC)
                    } else {
                        Typeface.DEFAULT
                    }
                }
                canvas.drawText(
                    annotation.text,
                    annotation.xFrac * pageWidth,
                    annotation.yFrac * pageHeight,
                    paint
                )
            }
        }
    }
}

private fun uniqueEditedName(context: android.content.Context, desired: String): String {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return desired
    // MediaStore auto-uniquifies display names on insert; keep desired name.
    return desired
}
