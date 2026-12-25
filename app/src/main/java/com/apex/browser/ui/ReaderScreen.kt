package com.apex.browser.ui

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

data class ReaderData(
    val title: String,
    val url: String,
    val text: String
)

/**
 * Distraction-free reader view over Gecko's extracted page text, with
 * on-device read-aloud (Listen) via Android TextToSpeech.
 */
@Composable
fun ReaderScreen(
    data: ReaderData,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    // Keyed by data so a new article never inherits the last one's font/TTS state.
    var fontSize by remember(data) { mutableFloatStateOf(18f) }
    var speaking by remember(data) { mutableStateOf(false) }
    var engine by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsFailed by remember { mutableStateOf(false) }
    var lastUtteranceId by remember(data) { mutableStateOf<String?>(null) }
    val paragraphs = remember(data) {
        data.text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    }

    // M5: Back closes the reader itself, never the tab underneath.
    BackHandler { onClose() }

    DisposableEffect(Unit) {
        // The init callback can land after disposal (slow engine bind);
        // never publish the engine into a dead composition.
        var disposed = false
        lateinit var tts: TextToSpeech
        tts = TextToSpeech(context) { status ->
            if (disposed) {
                runCatching { tts.shutdown() }
            } else if (status == TextToSpeech.SUCCESS) {
                engine = tts
                ttsFailed = false
                runCatching { tts.language = Locale.getDefault() }
                // Clear "speaking" when the last chunk actually finishes
                // (or errors) instead of leaving Listen stuck on "Stop".
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == lastUtteranceId) speaking = false
                    }
                    @Deprecated("Overrides the deprecated Android listener method; kept so older Android versions still get error callbacks.")
                    override fun onError(utteranceId: String?) {
                        if (utteranceId == lastUtteranceId) speaking = false
                    }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (utteranceId == lastUtteranceId) speaking = false
                    }
                })
            } else {
                ttsFailed = true
            }
        }
        onDispose {
            disposed = true
            runCatching {
                tts.stop()
                tts.shutdown()
            }
        }
    }

    // A new article in the same composition must not inherit the old
    // article's speech: stop the engine and reset the speaking state
    // (the engine itself is reused; only the utterance stream resets).
    LaunchedEffect(data) {
        engine?.stop()
        speaking = false
        lastUtteranceId = null
    }

    fun speak() {
        val active = engine ?: return
        if (paragraphs.isEmpty()) return
        active.stop()
        val chunks = mutableListOf<String>()
        var current = StringBuilder()
        fun flush() {
            if (current.isNotEmpty()) {
                chunks += current.toString()
                current = StringBuilder()
            }
        }
        for (paragraph in paragraphs) {
            if (paragraph.length > 1800) {
                flush()
                var start = 0
                while (start < paragraph.length) {
                    val end = minOf(start + 1800, paragraph.length)
                    chunks += paragraph.substring(start, end)
                    start = end
                }
                continue
            }
            if (current.length + paragraph.length + 1 > 1800) flush()
            if (current.isNotEmpty()) current.append("\n")
            current.append(paragraph)
        }
        flush()
        if (chunks.isEmpty()) {
            speaking = false
            return
        }
        var anyAccepted = false
        var lastAcceptedId: String? = null
        chunks.forEachIndexed { index, chunk ->
            val result = active.speak(
                chunk,
                if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
                null,
                "apex-reader-$index"
            )
            if (result == TextToSpeech.SUCCESS) {
                anyAccepted = true
                lastAcceptedId = "apex-reader-$index"
            }
        }
        // Track the last ACCEPTED utterance, not the last chunk: if the
        // final chunk was rejected its done callback never fires, which
        // left the button stuck on "Stop" forever. If every chunk was
        // rejected, no callbacks will arrive at all — stay on "Listen".
        lastUtteranceId = lastAcceptedId
        speaking = anyAccepted
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("Close") }
            Text(
                "Reader",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                maxLines = 1
            )
            TextButton(
                onClick = {
                    if (speaking) {
                        engine?.stop()
                        speaking = false
                    } else {
                        speak()
                    }
                },
                enabled = engine != null && !ttsFailed && paragraphs.isNotEmpty()
            ) {
                Text(if (speaking) "Stop" else "Listen")
            }
            TextButton(
                onClick = { fontSize = (fontSize - 2f).coerceAtLeast(13f) },
                enabled = fontSize > 13f
            ) {
                Text("A-")
            }
            TextButton(
                onClick = { fontSize = (fontSize + 2f).coerceAtMost(32f) },
                enabled = fontSize < 32f
            ) {
                Text("A+")
            }
        }
        if (ttsFailed) {
            Text(
                "Voice unavailable on this device",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            if (data.title.isNotBlank()) {
                Text(
                    data.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(8.dp))
            }
            Text(
                data.url,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(18.dp))
            if (paragraphs.isEmpty()) {
                Text(
                    "No readable text could be extracted from this page.",
                    fontSize = fontSize.sp,
                    lineHeight = (fontSize * 1.45f).sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                paragraphs.forEach { paragraph ->
                    Text(
                        paragraph,
                        fontSize = fontSize.sp,
                        lineHeight = (fontSize * 1.45f).sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(14.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
