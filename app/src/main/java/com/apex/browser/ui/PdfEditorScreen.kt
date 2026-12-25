package com.apex.browser.ui

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.text.StaticLayout
import android.text.TextPaint
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    onSaved: (String) -> Unit,
    onSavingChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val file = remember(filePath) { File(filePath) }
    val renderer = remember(file) {
        // Own the fd explicitly: if the PdfRenderer constructor throws,
        // the descriptor must be closed here instead of leaking until GC.
        val fd = runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull()
        fd?.let { descriptor ->
            runCatching { PdfRenderer(descriptor) }.getOrElse {
                runCatching { descriptor.close() }
                null
            }
        }
    }
    DisposableEffect(file) {
        onDispose { runCatching { renderer?.close() } }
    }

    // M16: all editor state is keyed by filePath — opening a different PDF
    // in the same composition must not inherit annotations/tools/save state.
    var annotations by remember(filePath) { mutableStateOf<Map<Int, List<PdfAnnotation>>>(emptyMap()) }
    var tool by remember(filePath) { mutableStateOf(PdfTool.DRAW) }
    var color by remember(filePath) { mutableStateOf(EditorColors[0]) }
    var lastTouchedPage by remember(filePath) { mutableStateOf(0) }
    var pendingPlacement by remember(filePath) { mutableStateOf<Pair<Int, Pair<Float, Float>>?>(null) }
    var pendingText by remember(filePath) { mutableStateOf("") }
    var saving by remember(filePath) { mutableStateOf(false) }
    // M9: save failures surface in the UI, not only in logcat.
    var saveError by remember(filePath) { mutableStateOf<String?>(null) }

    // M5/H7: Back closes the editor (unless a save is in flight, in which
    // case the close button is disabled for the same reason).
    BackHandler(enabled = !saving) { onClose() }

    // Report save state to the VM so its global Back/close paths also refuse
    // to tear the editor down mid-save; reset on dispose.
    androidx.compose.runtime.LaunchedEffect(saving) {
        onSavingChanged(saving)
    }
    DisposableEffect(filePath) {
        onDispose { onSavingChanged(false) }
    }

    fun addAnnotation(page: Int, annotation: PdfAnnotation) {
        // Drags can leave the composable bounds, producing fractions
        // outside [0,1]; clamp at the boundary so stored annotations
        // (and the text-layout width derived from them) stay sane.
        val clamped = when (annotation) {
            is StrokeAnnotation -> annotation.copy(
                points = annotation.points.map { (x, y) ->
                    x.coerceIn(0f, 1f) to y.coerceIn(0f, 1f)
                }
            )
            is TextAnnotation -> annotation.copy(
                xFrac = annotation.xFrac.coerceIn(0f, 1f),
                yFrac = annotation.yFrac.coerceIn(0f, 1f),
                sizeFrac = annotation.sizeFrac.coerceIn(0.005f, 0.25f)
            )
        }
        val current = annotations[page].orEmpty()
        annotations = annotations + (page to current + clamped)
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
                            saveError = null
                            scope.launch {
                                try {
                                    val name = withContext(Dispatchers.IO) {
                                        saveEditedPdf(context, file, renderer, annotations)
                                    }
                                    onSaved(name)
                                } catch (t: Throwable) {
                                    saving = false
                                    saveError = "Save failed — ${t.message ?: "could not write to Downloads"}"
                                    android.util.Log.w("PdfEditor", "Save failed", t)
                                }
                            }
                        }
                    },
                    enabled = renderer != null && !saving
                ) {
                    Text(if (saving) "Saving…" else "Save")
                }
                // H7: closing mid-save would tear down the renderer (via
                // DisposableEffect) under the saving coroutine.
                IconButton(onClick = onClose, enabled = !saving) {
                    Text("✕", style = MaterialTheme.typography.titleLarge)
                }
            }
        )

        saveError?.let { errorText ->
            Text(
                errorText,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        if (renderer == null) {
            Text(
                "Unable to open this PDF.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp)
            )
            return@Column
        }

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
            EditorColors.forEachIndexed { index, option ->
                val selected = color == option
                Box(
                    Modifier
                        .size(40.dp)
                        .clickable { color = option }
                        .semantics {
                            contentDescription = "Colour ${index + 1}${if (selected) ", selected" else ""}"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(option)
                            .then(
                                if (selected) {
                                    Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                } else {
                                    Modifier
                                }
                            )
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            val pageAnnotations = annotations[lastTouchedPage].orEmpty()
            TextButton(
                onClick = {
                    if (pageAnnotations.isNotEmpty()) {
                        annotations = annotations + (lastTouchedPage to pageAnnotations.dropLast(1))
                    }
                },
                enabled = pageAnnotations.isNotEmpty()
            ) {
                Text("Undo")
            }
            TextButton(
                onClick = {
                    annotations = annotations - lastTouchedPage
                },
                enabled = pageAnnotations.isNotEmpty()
            ) {
                Text("Clear page ${lastTouchedPage + 1}")
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp),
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
    val rendered by produceState<Pair<ImageBitmap, Float>?>(null, pageIndex, renderer) {
        value = withContext(Dispatchers.IO) { renderPage(renderer, pageIndex, 1200) }
    }
    val aspect = rendered?.second ?: 0.7071f
    var currentStroke by remember(pageIndex, renderer) { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }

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
                    .pointerInput(tool, color, pageIndex, rendered != null) {
                        // M16: no annotation gestures until the page bitmap
                        // is ready — fractions against aspect-guessed layout
                        // would land in the wrong place once rendered.
                        if (rendered == null) return@pointerInput
                        when (tool) {
                            PdfTool.DRAW -> detectDragGestures(
                                onDragStart = { offset ->
                                    currentStroke = listOf(
                                        offset.x / size.width.coerceAtLeast(1) to
                                            offset.y / size.height.coerceAtLeast(1)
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
                                    setColor(annotation.color.toArgb())
                                    textSize = annotation.sizeFrac * width
                                    typeface = if (annotation.signature) {
                                        Typeface.create(Typeface.SERIF, Typeface.ITALIC)
                                    } else {
                                        Typeface.DEFAULT
                                    }
                                }
                                // M16: multiline via StaticLayout instead of
                                // a single clipped drawText line.
                                drawMultilineText(
                                    canvas = this,
                                    text = annotation.text,
                                    x = annotation.xFrac * width,
                                    y = annotation.yFrac * height,
                                    availableWidth = width - annotation.xFrac * width,
                                    paint = paint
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

/** M16: wraps [text] into [availableWidth] and draws every line. */
private fun drawMultilineText(
    canvas: android.graphics.Canvas,
    text: String,
    x: Float,
    y: Float,
    availableWidth: Float,
    paint: Paint
) {
    val widthPx = availableWidth.toInt().coerceAtLeast(1)
    val textPaint = TextPaint(paint)
    val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, widthPx)
        .setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(0f, 1f)
        .setIncludePad(false)
        .build()
    val saveCount = canvas.save()
    try {
        canvas.translate(x, y)
        layout.draw(canvas)
    } finally {
        canvas.restoreToCount(saveCount)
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
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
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
        // H7: hold the renderer lock for the WHOLE save (open/render/draw/
        // close per page). Previously only openPage was synchronized, so a
        // UI renderPage could interleave and throw "page already open".
        synchronized(renderer) {
        for (index in 0 until renderer.pageCount) {
            val page = renderer.openPage(index)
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
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                canvas.drawBitmap(
                    bitmap,
                    null,
                    RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()),
                    null
                )
                // Pixels are copied by drawBitmap; release the (potentially
                // multi-MB) native bitmap now instead of at GC whim.
                bitmap.recycle()
                drawAnnotations(canvas, page.width, page.height, annotations[index].orEmpty())
                document.finishPage(pdfPage)
            } finally {
                page.close()
            }
        }
        } // synchronized(renderer)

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
            // M9: a null stream is a failure, not a silent empty "success".
            // Delete the pending row on any failure so no zombie
            // IS_PENDING=1 entry is left in Downloads.
            val out = try {
                resolver.openOutputStream(uri)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
            if (out == null) {
                runCatching { resolver.delete(uri, null, null) }
                error("Unable to open Downloads file for writing")
            }
            try {
                out.use { stream -> document.writeTo(stream) }
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
            val done = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            val updatedRows = try {
                resolver.update(uri, done, null, null)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
            if (updatedRows <= 0) {
                runCatching { resolver.delete(uri, null, null) }
                error("Unable to publish PDF in Downloads")
            }
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: context.filesDir
            val target = File(dir, outputName)
            try {
                target.outputStream().use { out -> document.writeTo(out) }
            } catch (t: Throwable) {
                runCatching { target.delete() }
                throw t
            }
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
                // M16: same multiline layout as the on-screen preview.
                drawMultilineText(
                    canvas = canvas,
                    text = annotation.text,
                    x = annotation.xFrac * pageWidth,
                    y = annotation.yFrac * pageHeight,
                    availableWidth = pageWidth - annotation.xFrac * pageWidth,
                    paint = paint
                )
            }
        }
    }
}

private fun uniqueEditedName(context: android.content.Context, desired: String): String {
    // Sanitize: the base name comes from the source file name; strip any
    // path separators / control characters and bound the length so the
    // result is always a plain Downloads display name.
    val clean = desired.map { c ->
        if (c == '/' || c == '\\' || c < ' ') '_' else c
    }.joinToString("").trim().take(128)
        .ifBlank { "edited.pdf" }
    val dot = clean.lastIndexOf('.')
    val stem = if (dot > 0) clean.substring(0, dot) else clean
    val ext = if (dot > 0) clean.substring(dot) else ".pdf"

    fun candidate(n: Int): String = if (n == 0) clean else "$stem ($n)$ext"

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        // MediaStore does not reliably uniquify DISPLAY_NAME on insert
        // across OEMs (and the returned name may differ from `desired`
        // only in the row we just wrote), so probe for an unused name.
        val resolver = context.contentResolver
        val taken = HashSet<String>()
        runCatching {
            resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Downloads.DISPLAY_NAME),
                null, null, null
            )?.use { cursor ->
                val col = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    cursor.getString(col)?.let { taken.add(it) }
                }
            }
        }
        var n = 0
        while (candidate(n) in taken && n < 1000) n++
        return candidate(n)
    }
    // Pre-Q path writes a real File in app Downloads storage, where the
    // old code silently overwrote any existing file with the same name.
    val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        ?: context.filesDir
    var n = 0
    while (File(dir, candidate(n)).exists() && n < 1000) n++
    return candidate(n)
}
