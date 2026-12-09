package com.apex.browser.apexInternal.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.apex.browser.apexInternal.InternalHeader
import com.apex.browser.apexInternal.ToolCard
import kotlin.math.min
import kotlin.random.Random

/** Minimum gap (fraction of canvas width) kept between consecutive Dino obstacles. */
private const val MIN_OBSTACLE_SPACING = 0.35f

/** Aim Trainer round length in seconds. */
private const val AIM_ROUND_SECONDS = 15f

@Composable
fun ApexGamesPage() {
    var game by remember { mutableStateOf("dino") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        InternalHeader("Games", "apex://games · tiny games that run offline")
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Both stay enabled; the filled style marks the current game
            // instead of looking disabled.
            if (game == "dino") {
                Button(onClick = { game = "dino" }) { Text("Dino Runner") }
            } else {
                OutlinedButton(onClick = { game = "dino" }) { Text("Dino Runner") }
            }
            if (game == "aim") {
                Button(onClick = { game = "aim" }) { Text("Aim Trainer") }
            } else {
                OutlinedButton(onClick = { game = "aim" }) { Text("Aim Trainer") }
            }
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
    var expanded by remember { mutableStateOf(true) }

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

    LaunchedEffect(started, gameOver, expanded) {
        if (started && !gameOver && expanded) {
            lastFrame = withFrameMillis { it }
            while (started && !gameOver && expanded) {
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
                    // Move every obstacle, then recycle any that left the
                    // screen. A recycled obstacle only respawns at least
                    // MIN_OBSTACLE_SPACING past the rightmost other obstacle,
                    // so spawns can never land on top of an existing one.
                    val movedObstacles = obstacles.map { it - speed * dt }.toMutableList()
                    for (i in movedObstacles.indices) {
                        if (movedObstacles[i] < -0.08f) {
                            val rightmostOther = movedObstacles
                                .filterIndexed { otherIndex, _ -> otherIndex != i }
                                .maxOrNull() ?: 0f
                            movedObstacles[i] = maxOf(
                                1.05f + Random.nextFloat() * 0.45f,
                                rightmostOther + MIN_OBSTACLE_SPACING
                            )
                        }
                    }
                    obstacles = movedObstacles
                    val hit = obstacles.any { x -> x in 0.10f..0.20f && airborneHeight < 0.10f }
                    if (hit) gameOver = true
                }
            }
        }
    }

    ToolCard(
        "Dino Runner",
        initiallyExpanded = true,
        onExpandedChange = { expanded = it }
    ) {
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
                    .semantics {
                        contentDescription = when {
                            !started -> "Dino Runner game area, tap to start"
                            gameOver -> "Dino Runner game area, tap to restart"
                            else -> "Dino Runner game area, tap to jump"
                        }
                        onClick {
                            jump()
                            true
                        }
                    }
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
    var timeLeft by remember { mutableFloatStateOf(AIM_ROUND_SECONDS) }
    var running by remember { mutableStateOf(false) }
    var roundStartMillis by remember { mutableLongStateOf(0L) }
    var expanded by remember { mutableStateOf(true) }

    // Timer is derived from the round start timestamp each frame, so
    // frame drops / scheduling delays do not accumulate drift the way a
    // fixed 100ms delay loop would.
    LaunchedEffect(running, roundStartMillis, expanded) {
        if (running && expanded) {
            while (running && expanded) {
                withFrameMillis {
                    val elapsedSeconds =
                        (System.currentTimeMillis() - roundStartMillis) / 1000f
                    timeLeft = (AIM_ROUND_SECONDS - elapsedSeconds)
                        .coerceAtLeast(0f)
                    if (timeLeft <= 0f) running = false
                }
            }
        }
    }

    fun newTarget() {
        target = (0.12f + Random.nextFloat() * 0.76f) to (0.15f + Random.nextFloat() * 0.7f)
    }

    ToolCard(
        "Aim Trainer",
        initiallyExpanded = true,
        onExpandedChange = { newExpanded ->
            if (newExpanded && running && roundStartMillis > 0L) {
                // Resume: rewind the start timestamp so folded time does
                // not drain the round.
                val elapsedMillis = ((AIM_ROUND_SECONDS - timeLeft) * 1000f).toLong()
                roundStartMillis = System.currentTimeMillis() - elapsedMillis
            }
            expanded = newExpanded
        }
    ) {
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
                    .semantics {
                        contentDescription = if (running) {
                            "Aim Trainer game area, tap the target"
                        } else {
                            "Aim Trainer game area, tap Start to begin"
                        }
                    }
                    .pointerInput(running, target) {
                        detectTapGestures { offset ->
                            if (!running) return@detectTapGestures
                            // Hit-test in actual canvas pixels: the target is
                            // a circle whose radius derives from the smaller
                            // canvas dimension, matching the drawn circle.
                            val centerX = target.first * size.width
                            val centerY = target.second * size.height
                            val radius = min(size.width, size.height) * 0.07f
                            val dx = offset.x - centerX
                            val dy = offset.y - centerY
                            val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                            if (dist <= radius) {
                                score++
                                newTarget()
                            }
                        }
                    }
            ) {
                if (running) {
                    val center = Offset(
                        target.first * size.width,
                        target.second * size.height
                    )
                    val radius = min(size.width, size.height) * 0.07f
                    drawCircle(
                        color = Color(0xFFB3261E),
                        radius = radius,
                        center = center
                    )
                    drawCircle(
                        color = Color.White,
                        radius = radius * 0.45f,
                        center = center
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
                timeLeft = AIM_ROUND_SECONDS
                newTarget()
                roundStartMillis = System.currentTimeMillis()
                running = true
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (running) "Restart 15s round" else "Start 15s round")
        }
    }
}
