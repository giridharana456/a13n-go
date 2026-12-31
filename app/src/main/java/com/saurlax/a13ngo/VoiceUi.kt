package com.saurlax.a13ngo

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.math.abs

/** Voice settings for Nix AI: wake phrase, hands-free follow-up and read-aloud speed. */
internal object VoicePrefs {
    private const val FILE = "live_mobile"
    private const val WAKE = "voice_wake_enabled"
    private const val PHRASE = "voice_wake_phrase"
    private const val HANDS_FREE = "voice_hands_free"
    private const val RATE = "voice_speech_rate"
    const val DEFAULT_PHRASE = "hey nix"
    val SPEEDS = listOf(0.8f, 1.0f, 1.25f, 1.5f)

    fun wake(context: Context): Boolean = sp(context).getBoolean(WAKE, false)
    fun setWake(context: Context, on: Boolean) = sp(context).edit().putBoolean(WAKE, on).apply()

    fun phrase(context: Context): String =
        sp(context).getString(PHRASE, null)?.trim()?.ifEmpty { null } ?: DEFAULT_PHRASE
    fun setPhrase(context: Context, value: String) =
        sp(context).edit().putString(PHRASE, value.trim().ifEmpty { DEFAULT_PHRASE }).apply()

    fun handsFree(context: Context): Boolean = sp(context).getBoolean(HANDS_FREE, false)
    fun setHandsFree(context: Context, on: Boolean) = sp(context).edit().putBoolean(HANDS_FREE, on).apply()

    fun rate(context: Context): Float = sp(context).getFloat(RATE, 1f).coerceIn(SPEEDS.first(), SPEEDS.last())
    fun setRate(context: Context, value: Float) =
        sp(context).edit().putFloat(RATE, value.coerceIn(SPEEDS.first(), SPEEDS.last())).apply()

    fun rateIndex(rate: Float): Int = SPEEDS.indices.minByOrNull { abs(SPEEDS[it] - rate) } ?: 1

    private fun sp(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

/**
 * Finds the wake phrase in speech recognition output ("Hey Nix, what's the time" → "what's the time").
 * Same idea as MuseDive's core WakeWord: exact substring first (works for scripts without spaces), then a
 * tolerant word match allowing one misheard letter in a word of four or more letters.
 */
internal object NixWakeWord {
    fun match(phrase: String, heard: String, tolerant: Boolean = true): String? {
        val wanted = clean(phrase).lowercase()
        if (wanted.isEmpty()) return null
        val speech = clean(heard)
        if (speech.isEmpty()) return null
        val lower = speech.lowercase()
        val spaced = wanted.contains(' ')
        val at = lower.indexOf(wanted)
        if (at >= 0 && (!spaced || at == 0 || speech[at - 1] == ' ')) {
            val end = at + wanted.length
            if (!spaced || end == speech.length || speech[end] == ' ') return speech.substring(end).trim()
        }
        if (!tolerant) return null
        val phraseWords = wanted.split(' ')
        val words = speech.split(' ')
        if (phraseWords.size > words.size) return null
        for (start in 0..words.size - phraseWords.size) {
            if (phraseWords.indices.all { near(phraseWords[it], words[start + it].lowercase()) }) {
                return words.drop(start + phraseWords.size).joinToString(" ")
            }
        }
        return null
    }

    private fun clean(text: String): String = buildString {
        var space = true
        for (ch in text) {
            if (ch.isLetterOrDigit()) {
                append(ch)
                space = false
            } else if (ch == '\'' || ch == '’') {
                // keep contractions as one word
            } else if (!space) {
                append(' ')
                space = true
            }
        }
        while (isNotEmpty() && last() == ' ') setLength(length - 1)
    }

    private fun near(wanted: String, got: String): Boolean {
        if (wanted == got) return true
        // One edit is tolerated only when the words start alike: "nix" heard as "nixx" yes, "nix" as "fix" no.
        if (wanted.length < 3 || got.length < 3) return false
        if (wanted.first() != got.first()) return false
        if (abs(wanted.length - got.length) > 1) return false
        var previous = IntArray(got.length + 1) { it }
        for (i in 1..wanted.length) {
            val current = IntArray(got.length + 1)
            current[0] = i
            for (j in 1..got.length) {
                val cost = if (wanted[i - 1] == got[j - 1]) 0 else 1
                current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
            }
            previous = current
        }
        return previous[got.length] <= 1
    }
}

/**
 * Voice input for the chat composer. Two modes share one SpeechRecognizer:
 *  - Command: listen for one phrase and hand the text to [onText] (microphone button, hands-free follow-up).
 *  - Wake: keep listening for the wake phrase while the chat is on screen; a phrase with a command sends it
 *    straight away, a phrase alone switches to Command to catch what follows.
 */
internal class VoiceController(private val context: Context, private var onText: (String) -> Unit) {
    var listening by mutableStateOf(false)
        private set
    var inCommand by mutableStateOf(false)
        private set

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var wakeWanted = false
    private var rebuilding = false

    fun onTextListener(listener: (String) -> Unit) {
        onText = listener
    }

    fun permitted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Listen for one command. Ignored while wake listening is not wanted or no speech recognition exists. */
    fun listenOnce() {
        if (!permitted() || !SpeechRecognizer.isRecognitionAvailable(context)) return
        main.post {
            cancelWakeLoop()
            inCommand = true
            ensureRecognizer()?.let { start(it) }
        }
    }

    /** Toggle the microphone button: start a one-shot listen, or stop whatever is listening. */
    fun toggleCommand() {
        if (inCommand || listening) stop() else listenOnce()
    }

    fun stop() {
        main.post {
            inCommand = false
            cancelWakeLoop()
            release()
        }
    }

    /** Wake mode on/off (the chat screen calls this when resumed / paused and when the setting changes). */
    fun setWake(on: Boolean) {
        main.post {
            wakeWanted = on
            if (on) {
                if (inCommand) return@post
                ensureRecognizer()?.let { start(it) }
            } else if (!inCommand) release()
        }
    }

    /** Hand back the wake loop after a command was sent (unless a new command is running). */
    fun resumeWake() {
        main.post {
            if (wakeWanted && !inCommand) ensureRecognizer()?.let { start(it) }
        }
    }

    fun close() {
        main.post {
            wakeWanted = false
            inCommand = false
            release()
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        recognizer?.let { return it }
        val created = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull() ?: return null
        created.setRecognitionListener(listener)
        recognizer = created
        return created
    }

    private fun start(r: SpeechRecognizer) {
        if (listening) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        listening = runCatching { r.startListening(intent) }.isSuccess
        if (!listening) retry(REBUILD_MS, rebuild = true)
    }

    private fun release() {
        listening = false
        val r = recognizer
        recognizer = null
        if (r != null) runCatching {
            r.cancel()
            r.destroy()
        }
    }

    private fun cancelWakeLoop() {
        main.removeCallbacks(restart)
        rebuilding = false
    }

    private fun retry(delayMs: Long, rebuild: Boolean = false) {
        if (rebuilding) return
        rebuilding = true
        main.postDelayed(restart, delayMs)
        if (rebuild) pendingRebuild = true
    }

    private var pendingRebuild = false
    private val restart = Runnable {
        rebuilding = false
        if (!wakeWanted && !inCommand) return@Runnable
        if (pendingRebuild) {
            pendingRebuild = false
            release()
        }
        ensureRecognizer()?.let { start(it) }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
        override fun onPartialResults(partialResults: Bundle?) = Unit

        override fun onResults(results: Bundle?) {
            listening = false
            val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val speech = heard.firstOrNull()?.trim().orEmpty()
            if (inCommand) {
                inCommand = false
                if (speech.isNotEmpty()) onText(speech)
                // After a first wake hit without a command, the chat replies; hands-free or the next phrase listens again.
                return
            }
            if (!wakeWanted) return
            val phrase = VoicePrefs.phrase(context)
            val hit = heard.firstNotNullOfOrNull { NixWakeWord.match(phrase, it) }
            if (hit == null) {
                retry(NO_MATCH_MS)
                return
            }
            if (hit.isNotEmpty()) {
                onText(hit)
                retry(FOLLOW_MS)
            } else {
                // Phrase alone: listen for the command that follows.
                inCommand = true
                retry(FOLLOW_MS)
            }
        }

        override fun onError(error: Int) {
            listening = false
            if (!wakeWanted && !inCommand) return
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    wakeWanted = false
                    inCommand = false
                    release()
                }
                SpeechRecognizer.ERROR_CLIENT -> retry(REBUILD_MS, rebuild = true)
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> retry(BUSY_MS, rebuild = true)
                else -> retry(RETRY_MS)
            }
        }
    }

    private companion object {
        const val NO_MATCH_MS = 120L
        const val FOLLOW_MS = 350L
        const val RETRY_MS = 400L
        const val BUSY_MS = 900L
        const val REBUILD_MS = 60L
    }
}

/** shadcn/ui-style card: hairline border on the surface colour with generous padding. */
@Composable
internal fun VxCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.fillMaxWidth()
            .background(colors.surface, shape)
            .border(1.dp, colors.outlineVariant, shape)
            .padding(14.dp),
    ) { content() }
}

/** Radix-style switch row: the whole row toggles and carries Switch semantics. */
@Composable
internal fun VxSwitchRow(title: String, checked: Boolean, description: String? = null, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** shadcn/ui-style segmented tabs for choosing one of a few values. */
@Composable
internal fun VxSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .background(colors.surfaceVariant, RoundedCornerShape(8.dp))
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(8.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEachIndexed { index, label ->
            val on = index == selected
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = if (on) colors.onPrimary else colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .background(if (on) colors.primary else Color.Transparent, RoundedCornerShape(6.dp))
                    .clickable(role = Role.Tab) { onSelect(index) }
                    .padding(vertical = 9.dp, horizontal = 2.dp),
            )
        }
    }
}

/** shadcn/ui-style input with a hairline border and a placeholder inside. */
@Composable
internal fun VxInput(value: String, onChange: (String) -> Unit, placeholder: String = "") {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth()
                    .background(colors.surface, shape)
                    .border(1.dp, colors.outlineVariant, shape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant.copy(alpha = 0.7f))
                inner()
            }
        },
    )
}

/** Voice settings block shown inside the shared settings panel (and usable on its own). */
@Composable
internal fun VoiceSettingsPanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var wake by remember { mutableStateOf(VoicePrefs.wake(context)) }
    var handsFree by remember { mutableStateOf(VoicePrefs.handsFree(context)) }
    var rate by remember { mutableStateOf(VoicePrefs.rate(context)) }
    var phrase by remember { mutableStateOf(VoicePrefs.phrase(context)) }
    val micGrant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val colors = MaterialTheme.colorScheme
    val caption: @Composable (String) -> Unit = { label ->
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariant)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        caption(stringResource(R.string.voice_section))
        VxCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                VxSwitchRow(
                    stringResource(R.string.voice_wake),
                    wake,
                    stringResource(R.string.voice_wake_body),
                ) { on ->
                    wake = on
                    VoicePrefs.setWake(context, on)
                    if (on) micGrant.launch(Manifest.permission.RECORD_AUDIO)
                }
                caption(stringResource(R.string.voice_wake_phrase))
                VxInput(phrase, { phrase = it; VoicePrefs.setPhrase(context, it) }, VoicePrefs.DEFAULT_PHRASE)
                VxSwitchRow(
                    stringResource(R.string.voice_hands_free),
                    handsFree,
                    stringResource(R.string.voice_hands_free_body),
                ) { on ->
                    handsFree = on
                    VoicePrefs.setHandsFree(context, on)
                }
                caption(stringResource(R.string.voice_speed))
                VxSegmented(
                    VoicePrefs.SPEEDS.map { if (it == 1f) "1×" else "${it}×".replace(".0×", "×") },
                    VoicePrefs.rateIndex(rate),
                ) { index ->
                    rate = VoicePrefs.SPEEDS[index]
                    VoicePrefs.setRate(context, rate)
                }
                Text(
                    stringResource(R.string.voice_battery_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}
