package com.apex.browser.ui

import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.random.Random

enum class ApexPage { HOME, TOOLS, GAMES, NONE }

/** Maps an internal apex:// URL to its native page (pure, unit-tested). */
fun apexPageFor(url: String?): ApexPage {
    val normalized = url?.trim()?.lowercase()?.trimEnd('/') ?: return ApexPage.NONE
    return when {
        normalized == "apex://home" || normalized == "apex://newtab" -> ApexPage.HOME
        normalized == "apex://tools" || normalized.startsWith("apex://tools/") -> ApexPage.TOOLS
        normalized == "apex://games" || normalized.startsWith("apex://games/") -> ApexPage.GAMES
        else -> ApexPage.NONE
    }
}

/** Canonical apex:// URL for user input, or null when input is not apex://. */
fun canonicalApexUrl(input: String): String? {
    val trimmed = input.trim().lowercase().trimEnd('/')
    if (!trimmed.startsWith("apex://")) return null
    return when (apexPageFor(trimmed)) {
        ApexPage.TOOLS -> "apex://tools"
        ApexPage.GAMES -> "apex://games"
        else -> "apex://home"
    }
}

/** Small arithmetic evaluator for the calculator tool (no scripting deps). */
object CalculatorEngine {
    fun evaluate(expression: String): Double {
        val parser = Parser(expression.replace("×", "*").replace("÷", "/").replace(",", "."))
        val result = parser.parseExpression()
        parser.expectEnd()
        if (result.isNaN() || result.isInfinite()) throw IllegalArgumentException("Invalid result")
        return result
    }

    private class Parser(private val text: String) {
        private var index = 0

        fun expectEnd() {
            skipSpaces()
            if (index < text.length) throw IllegalArgumentException("Unexpected character")
        }

        fun parseExpression(): Double {
            var value = parseTerm()
            while (true) {
                skipSpaces()
                value = when (peek()) {
                    '+' -> { index++; value + parseTerm() }
                    '-' -> { index++; value - parseTerm() }
                    else -> return value
                }
            }
        }

        private fun parseTerm(): Double {
            var value = parseFactor()
            while (true) {
                skipSpaces()
                value = when (peek()) {
                    '*' -> { index++; value * parseFactor() }
                    '/' -> {
                        index++
                        val divisor = parseFactor()
                        if (divisor == 0.0) throw IllegalArgumentException("Division by zero")
                        value / divisor
                    }
                    '%' -> { index++; value % parseFactor() }
                    else -> return value
                }
            }
        }

        private fun parseFactor(): Double {
            skipSpaces()
            return when (peek()) {
                '-' -> { index++; -parseFactor() }
                '+' -> { index++; parseFactor() }
                '(' -> {
                    index++
                    val value = parseExpression()
                    skipSpaces()
                    if (peek() != ')') throw IllegalArgumentException("Missing )")
                    index++
                    value
                }
                else -> parseNumber()
            }
        }

        private fun parseNumber(): Double {
            skipSpaces()
            val start = index
            var seenDot = false
            while (index < text.length) {
                val c = text[index]
                if (c.isDigit()) {
                    index++
                } else if (c == '.' && !seenDot) {
                    seenDot = true
                    index++
                } else break
            }
            if (start == index) throw IllegalArgumentException("Expected a number")
            return text.substring(start, index).toDoubleOrNull()
                ?: throw IllegalArgumentException("Invalid number")
        }

        private fun peek(): Char? = text.getOrNull(index)
        private fun skipSpaces() {
            while (index < text.length && text[index].isWhitespace()) index++
        }
    }
}

@Composable
private fun InternalHeader(title: String, subtitle: String) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(4.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ToolCard(title: String, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
fun ApexToolsPage(
    onOpenPdfUrl: (String) -> Unit,
    onNavigate: (String) -> Unit
) {
    var pdfUrl by remember { mutableStateOf("") }
    var jsonInput by remember { mutableStateOf("") }
    var jsonOutput by remember { mutableStateOf("") }
    var b64Input by remember { mutableStateOf("") }
    var b64Output by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
    ) {
        InternalHeader("Tools", "apex://tools · small utilities that run entirely on your device")
        ToolCard("PDF editor") {
            Text(
                "Open a PDF from a URL to draw, add text and signatures. Saved copies go to Downloads.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = pdfUrl,
                onValueChange = { pdfUrl = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("PDF URL") },
                placeholder = { Text("https://example.com/file.pdf") }
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { onOpenPdfUrl(pdfUrl) },
                enabled = pdfUrl.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Open in PDF editor")
            }
            TextButton(onClick = { onNavigate("apex://games") }) {
                Text("Open games instead")
            }
        }
        Spacer(Modifier.height(14.dp))
        CalculatorTool()
        Spacer(Modifier.height(14.dp))
        ToolCard("JSON formatter") {
            OutlinedTextField(
                value = jsonInput,
                onValueChange = { jsonInput = it },
                modifier = Modifier.fillMaxWidth().height(110.dp),
                label = { Text("JSON") }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        jsonOutput = runCatching {
                            val trimmed = jsonInput.trim()
                            if (trimmed.startsWith("[")) {
                                JSONArray(trimmed).toString(2)
                            } else {
                                JSONObject(trimmed).toString(2)
                            }
                        }.getOrElse { "Invalid JSON: ${it.message}" }
                    },
                    enabled = jsonInput.isNotBlank()
                ) {
                    Text("Format")
                }
                OutlinedButton(
                    onClick = {
                        jsonOutput = runCatching {
                            val trimmed = jsonInput.trim()
                            if (trimmed.startsWith("[")) {
                                JSONArray(trimmed).toString().replace(", ", ",")
                            } else {
                                JSONObject(trimmed).toString().replace(", ", ",")
                            }
                        }.getOrElse { "Invalid JSON: ${it.message}" }
                    },
                    enabled = jsonInput.isNotBlank()
                ) {
                    Text("Minify")
                }
            }
            if (jsonOutput.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        jsonOutput,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ToolCard("Base64") {
            OutlinedTextField(
                value = b64Input,
                onValueChange = { b64Input = it },
                modifier = Modifier.fillMaxWidth().height(90.dp),
                label = { Text("Text") }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        b64Output = Base64.encodeToString(
                            b64Input.toByteArray(Charsets.UTF_8),
                            Base64.NO_WRAP
                        )
                    },
                    enabled = b64Input.isNotEmpty()
                ) {
                    Text("Encode")
                }
                OutlinedButton(
                    onClick = {
                        b64Output = runCatching {
                            String(Base64.decode(b64Input, Base64.NO_WRAP), Charsets.UTF_8)
                        }.getOrElse { "Invalid Base64: ${it.message}" }
                    },
                    enabled = b64Input.isNotEmpty()
                ) {
                    Text("Decode")
                }
            }
            if (b64Output.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        b64Output,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ToolCard("UUID generator") {
            var uuid by remember { mutableStateOf(UUID.randomUUID().toString()) }
            Text(
                uuid,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = { uuid = UUID.randomUUID().toString() }) {
                Text("Generate new")
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun CalculatorTool() {
    var expression by remember { mutableStateOf("") }
    var resultText by remember { mutableStateOf("") }
    val keys = listOf(
        listOf("C", "(", ")", "/"),
        listOf("7", "8", "9", "*"),
        listOf("4", "5", "6", "-"),
        listOf("1", "2", "3", "+"),
        listOf("0", ".", "%", "=")
    )
    ToolCard("Calculator") {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp)) {
                Text(
                    expression.ifBlank { "0" },
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2
                )
                if (resultText.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        resultText,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        keys.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                row.forEach { key ->
                    Surface(
                        onClick = {
                            when (key) {
                                "C" -> {
                                    expression = ""
                                    resultText = ""
                                }
                                "=" -> {
                                    resultText = runCatching {
                                        val value = CalculatorEngine.evaluate(expression)
                                        if (value == value.toLong().toDouble()) {
                                            value.toLong().toString()
                                        } else {
                                            value.toString()
                                        }
                                    }.getOrElse { "Error: ${it.message}" }
                                }
                                else -> {
                                    resultText = ""
                                    expression += key
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = if (key == "=") {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                key,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ApexGamesPage() {
    var game by remember { mutableStateOf("dino") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
    ) {
        InternalHeader("Games", "apex://games · tiny games that run offline")
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = { game = "dino" }, enabled = game != "dino") { Text("Dino Runner") }
            OutlinedButton(onClick = { game = "aim" }, enabled = game != "aim") { Text("Aim Trainer") }
        }
        Spacer(Modifier.height(14.dp))
        if (game == "dino") {
            DinoGame()
        } else {
            AimTrainerGame()
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun DinoGame() {
    var started by remember { mutableStateOf(false) }
    var gameOver by remember { mutableStateOf(false) }
    var airborneHeight by remember { mutableFloatStateOf(0f) }
    var velocity by remember { mutableFloatStateOf(0f) }
    var obstacles by remember { mutableStateOf(listOf(0.85f, 1.25f, 1.7f)) }
    var distance by remember { mutableFloatStateOf(0f) }
    var lastFrame by remember { mutableStateOf(0L) }

    fun reset() {
        airborneHeight = 0f
        velocity = 0f
        obstacles = listOf(0.85f, 1.25f, 1.7f)
        distance = 0f
        gameOver = false
        started = true
    }

    fun jump() {
        if (!started || gameOver) {
            reset()
        } else if (airborneHeight <= 0.001f) {
            velocity = 1.45f
        }
    }

    LaunchedEffect(started, gameOver) {
        if (started && !gameOver) {
            lastFrame = withFrameMillis { it }
            while (started && !gameOver) {
                withFrameMillis { frame ->
                    val dt = ((frame - lastFrame) / 1000f).coerceIn(0f, 0.05f)
                    lastFrame = frame
                    velocity -= 3.4f * dt
                    airborneHeight += velocity * dt
                    if (airborneHeight <= 0f) {
                        airborneHeight = 0f
                        velocity = 0f
                    }
                    val speed = 0.38f + distance * 0.004f
                    distance += speed * dt
                    obstacles = obstacles.map { x ->
                        val moved = x - speed * dt
                        if (moved < -0.08f) 1.05f + Random.nextFloat() * 0.45f else moved
                    }
                    val hit = obstacles.any { x -> x in 0.10f..0.20f && airborneHeight < 0.10f }
                    if (hit) gameOver = true
                }
            }
        }
    }

    ToolCard("Dino Runner") {
        Text(
            "Score: ${(distance * 10).toInt()} · tap to jump",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(240.dp)) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFFBFE3F2), Color(0xFFF6E7C8))
                        )
                    )
                    .pointerInput(started, gameOver) {
                        detectTapGestures { jump() }
                    }
            ) {
                val groundY = size.height * 0.84f
                drawRect(
                    color = Color(0xFF8A6D4B),
                    topLeft = Offset(0f, groundY),
                    size = Size(size.width, size.height - groundY)
                )
                obstacles.forEach { xFrac ->
                    val w = size.width * 0.035f
                    val h = size.height * 0.16f
                    drawRoundRect(
                        color = Color(0xFF2E7D32),
                        topLeft = Offset(xFrac * size.width, groundY - h),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                    drawRoundRect(
                        color = Color(0xFF2E7D32),
                        topLeft = Offset(xFrac * size.width - w * 0.35f, groundY - h * 0.7f),
                        size = Size(w * 0.7f, h * 0.45f),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }
                val dinoW = size.width * 0.075f
                val dinoH = size.height * 0.14f
                val dinoX = size.width * 0.12f
                val dinoY = groundY - dinoH - airborneHeight * size.height * 0.5f
                drawRoundRect(
                    color = Color(0xFF455A64),
                    topLeft = Offset(dinoX, dinoY),
                    size = Size(dinoW, dinoH),
                    cornerRadius = CornerRadius(10f, 10f)
                )
                drawCircle(
                    color = Color(0xFF455A64),
                    radius = dinoH * 0.32f,
                    center = Offset(dinoX + dinoW * 0.85f, dinoY + dinoH * 0.15f)
                )
                drawCircle(
                    color = Color.White,
                    radius = dinoH * 0.09f,
                    center = Offset(dinoX + dinoW * 0.95f, dinoY + dinoH * 0.08f)
                )
            }
            if (!started) {
                Text(
                    "Tap to start",
                    modifier = Modifier.align(Alignment.Center),
                    color = Color(0xFF263238),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            if (gameOver) {
                Text(
                    "Game over · ${(distance * 10).toInt()} · tap to restart",
                    modifier = Modifier.align(Alignment.Center),
                    color = Color(0xFFB3261E),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { reset() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (started && !gameOver) "Restart" else "Start")
        }
    }
}

@Composable
private fun AimTrainerGame() {
    var target by remember { mutableStateOf(0.5f to 0.5f) }
    var score by remember { mutableIntStateOf(0) }
    var timeLeft by remember { mutableFloatStateOf(15f) }
    var running by remember { mutableStateOf(false) }

    LaunchedEffect(running) {
        if (running) {
            while (running && timeLeft > 0f) {
                delay(100)
                timeLeft = (timeLeft - 0.1f).coerceAtLeast(0f)
                if (timeLeft <= 0f) running = false
            }
        }
    }

    fun newTarget() {
        target = (0.12f + Random.nextFloat() * 0.76f) to (0.15f + Random.nextFloat() * 0.7f)
    }

    ToolCard("Aim Trainer") {
        Text(
            if (running) "Score: $score · ${"%.1f".format(timeLeft)}s"
            else "Score: $score · tap Start, then tap the target",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(running, target) {
                        detectTapGestures { offset ->
                            if (!running) return@detectTapGestures
                            val dx = offset.x / size.width - target.first
                            val dy = offset.y / size.height - target.second
                            val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                            if (dist < 0.09f) {
                                score++
                                newTarget()
                            }
                        }
                    }
            ) {
                if (running) {
                    drawCircle(
                        color = Color(0xFFB3261E),
                        radius = size.width * 0.045f,
                        center = Offset(target.first * size.width, target.second * size.height)
                    )
                    drawCircle(
                        color = Color.White,
                        radius = size.width * 0.02f,
                        center = Offset(target.first * size.width, target.second * size.height)
                    )
                }
            }
            if (!running) {
                Text(
                    "Tap Start",
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                score = 0
                timeLeft = 15f
                newTarget()
                running = true
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Start 15s round")
        }
    }
}
