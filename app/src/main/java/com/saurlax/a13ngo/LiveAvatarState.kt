package com.saurlax.a13ngo

import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.saurlax.a13ngo.mobile.VoiceSession

internal enum class AvatarState(@param:StringRes val label: Int) {
    Idle(R.string.avatar_state_idle),
    Listening(R.string.avatar_state_listening),
    Thinking(R.string.avatar_state_thinking),
    Acting(R.string.avatar_state_acting),
    Speaking(R.string.avatar_state_speaking),
    Paused(R.string.avatar_state_paused),
    Error(R.string.avatar_state_error),
}

internal enum class AvatarTone { Calm, Happy, Curious, Concerned }

internal fun avatarToneOf(text: String): AvatarTone {
    val lower = text.lowercase()
    val concerned = listOf("sorry", "error", "failed", "can't", "cannot", "unable", "错误", "失败", "抱歉", "无法")
    val happy = listOf("done", "success", "great", "ready", "finished", "completed", "好的", "完成", "成功", "太棒")
    return when {
        concerned.any { lower.contains(it) } -> AvatarTone.Concerned
        text.contains('?') || text.contains('？') -> AvatarTone.Curious
        happy.any { lower.contains(it) } -> AvatarTone.Happy
        else -> AvatarTone.Calm
    }
}

/** Process-wide Live Mobile state shared by the page, the floating avatar and the Quick Settings tiles. */
internal object LiveAvatarState {
    var active by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    var muted by mutableStateOf(false)
        private set
    var recording by mutableStateOf(false)
        private set
    var work by mutableStateOf(VoiceSession.Work.IDLE)
        private set
    var speaking by mutableStateOf(false)
        private set
    var reply by mutableStateOf("")
        private set
    var userText by mutableStateOf("")
        private set
    var errorText by mutableStateOf<String?>(null)
        private set
    var tone by mutableStateOf(AvatarTone.Calm)
        private set
    private var problem by mutableStateOf(false)
    var state by mutableStateOf(AvatarState.Idle)
        private set
    var sendText: ((String) -> Boolean)? = null
        private set
    var togglePause: (() -> Unit)? = null
        private set
    var stop: (() -> Unit)? = null
        private set
    private var owner: Any? = null
    private val main = Handler(Looper.getMainLooper())
    private val speakOff = Runnable {
        speaking = false
        refresh()
    }
    private val listeners = mutableListOf<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        if (listener !in listeners) listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        listeners.toList().forEach { it() }
    }

    fun bind(owner: Any, send: (String) -> Boolean, togglePause: () -> Unit, stop: () -> Unit) {
        main.removeCallbacks(speakOff)
        this.owner = owner
        active = true
        paused = false
        muted = false
        recording = false
        work = VoiceSession.Work.IDLE
        speaking = false
        reply = ""
        userText = ""
        errorText = null
        problem = false
        tone = AvatarTone.Calm
        state = AvatarState.Idle
        sendText = send
        this.togglePause = togglePause
        this.stop = stop
        notifyListeners()
    }

    fun unbind(owner: Any) {
        if (this.owner !== owner) return
        main.removeCallbacks(speakOff)
        this.owner = null
        active = false
        paused = false
        muted = false
        recording = false
        work = VoiceSession.Work.IDLE
        speaking = false
        reply = ""
        userText = ""
        errorText = null
        problem = false
        state = AvatarState.Idle
        sendText = null
        togglePause = null
        stop = null
        notifyListeners()
    }

    fun requestTogglePause() {
        if (active) togglePause?.invoke()
    }

    fun requestStop() {
        stop?.invoke()
    }

    fun send(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val send = sendText ?: return false
        return send(trimmed)
    }

    fun onVoice(
        work: VoiceSession.Work,
        failed: Boolean,
        reply: String,
        paused: Boolean,
        muted: Boolean,
        recording: Boolean,
    ) {
        if (!active) return
        val previous = this.work
        this.work = work
        this.paused = paused
        this.muted = muted
        this.recording = recording
        if (reply.isNotBlank()) {
            updateReply(reply)
            when (work) {
                VoiceSession.Work.THINKING -> {
                    main.removeCallbacks(speakOff)
                    speaking = true
                }
                VoiceSession.Work.IDLE -> {
                    main.removeCallbacks(speakOff)
                    speaking = true
                    main.postDelayed(speakOff, speakDuration(reply))
                }
                else -> Unit
            }
        } else {
            when {
                paused -> stopSpeaking()
                work == VoiceSession.Work.ACTING -> stopSpeaking()
                work == VoiceSession.Work.THINKING && previous != VoiceSession.Work.THINKING -> stopSpeaking()
                work == VoiceSession.Work.IDLE && previous != VoiceSession.Work.IDLE -> stopSpeaking()
            }
        }
        if (failed) tone = AvatarTone.Concerned
        refresh()
    }

    fun onAssistant(text: String) {
        if (!active) return
        if (text.isBlank()) return
        errorText = null
        problem = false
        updateReply(text)
        speaking = true
        main.removeCallbacks(speakOff)
        main.postDelayed(speakOff, speakDuration(text))
        refresh()
    }

    fun onUser(text: String) {
        if (!active) return
        userText = text
        errorText = null
        problem = false
        stopSpeaking()
        refresh()
    }

    fun onTool() {
        if (!active) return
        errorText = null
        problem = false
        work = VoiceSession.Work.ACTING
        stopSpeaking()
        refresh()
    }

    fun onNotice(text: String) {
        if (!active || text.isBlank()) return
        errorText = text.take(280)
        problem = true
        tone = AvatarTone.Concerned
        refresh()
    }

    fun onIssue(text: String? = null) {
        if (!active) return
        errorText = text?.take(280)
        problem = true
        tone = AvatarTone.Concerned
        refresh()
    }

    private fun updateReply(text: String) {
        if (reply == text) return
        reply = text.take(6000)
        tone = avatarToneOf(text)
    }

    private fun stopSpeaking() {
        main.removeCallbacks(speakOff)
        speaking = false
    }

    private fun refresh() {
        state = when {
            !active -> AvatarState.Idle
            paused -> AvatarState.Paused
            problem -> AvatarState.Error
            speaking -> AvatarState.Speaking
            work == VoiceSession.Work.THINKING -> AvatarState.Thinking
            work == VoiceSession.Work.ACTING -> AvatarState.Acting
            recording && !muted -> AvatarState.Listening
            else -> AvatarState.Idle
        }
        notifyListeners()
    }

    private fun speakDuration(text: String): Long =
        (2200L + text.length * 55L).coerceIn(2200L, 15000L)
}
