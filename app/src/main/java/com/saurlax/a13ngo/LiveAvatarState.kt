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

internal enum class AvatarTone {
    Calm, Happy, Curious, Concerned, Excited, Sad, Surprised, Confused, Sleepy, Playful,
    Proud, Grateful, Serious, Shy, Brave, Bored, Hopeful, Annoyed, Thoughtful,
}

internal fun avatarToneOf(text: String): AvatarTone {
    val lower = text.lowercase()
    fun has(vararg words: String) = words.any { lower.contains(it) }
    return when {
        has("sorry", "error", "failed", "can't", "cannot", "unable", "错误", "失败", "抱歉", "无法") -> AvatarTone.Concerned
        has("sad", "unfortunately", "miss you", "cry", "伤心", "难过", "遗憾") -> AvatarTone.Sad
        has("angry", "annoying", "stop it", "hate", "生气", "讨厌", "烦人") -> AvatarTone.Annoyed
        has("wow", "awesome", "amazing", "yay", "let's go", "太棒", "哇塞", "好耶") -> AvatarTone.Excited
        has("haha", "lol", "hehe", "funny", "joke", "哈哈", "搞笑", "嘻嘻") -> AvatarTone.Playful
        has("congrats", "well done", "proud", "nailed it", "恭喜", "厉害", "干得漂亮") -> AvatarTone.Proud
        has("thank", "thanks", "grateful", "appreciate", "谢谢", "感谢") -> AvatarTone.Grateful
        has("hope", "soon", "wish", "looking forward", "期待", "希望") -> AvatarTone.Hopeful
        has("sleep", "tired", "yawn", "good night", "sleepy", "晚安", "困了", "睡觉") -> AvatarTone.Sleepy
        has("bored", "nothing to do", "无聊") -> AvatarTone.Bored
        has("shy", "blush", "害羞", "不好意思") -> AvatarTone.Shy
        has("brave", "don't worry", "i've got this", "放心", "勇敢", "交给我") -> AvatarTone.Brave
        has("important", "serious", "careful", "be careful", "注意", "严重", "小心") -> AvatarTone.Serious
        has("let me think", "maybe", "perhaps", "hmm", "我想想", "也许", "嗯") -> AvatarTone.Thoughtful
        has("wait", "really?", "what?", "huh", "为什么", "什么", "真的吗") -> AvatarTone.Surprised
        has("confused", "not sure", "unclear", "confusing", "不确定", "困惑") -> AvatarTone.Confused
        text.contains('?') || text.contains('？') -> AvatarTone.Curious
        has("done", "success", "great", "ready", "finished", "completed", "好的", "完成", "成功", "太棒") -> AvatarTone.Happy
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
    var toolName by mutableStateOf("")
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
        toolName = ""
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
        toolName = ""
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
        toolName = ""
        speaking = true
        main.removeCallbacks(speakOff)
        main.postDelayed(speakOff, speakDuration(text))
        refresh()
    }

    fun onThinking() {
        if (!active) return
        errorText = null
        problem = false
        work = VoiceSession.Work.THINKING
        toolName = ""
        stopSpeaking()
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

    fun onTool(tool: String = "") {
        if (!active) return
        errorText = null
        problem = false
        work = VoiceSession.Work.ACTING
        if (tool.isNotBlank()) toolName = tool.trim().take(48)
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

/** Wake phrase handling for the Nix AI avatar ("Hey Nix"). */
internal object NixWake {
    private val exact = setOf("nix", "heynix", "hinix", "hellonix", "heynixai", "你好nix", "嗨nix", "nix你好", "nix在吗")
    private val prefixes = listOf("heynix", "hinix", "hellonix", "你好nix", "嗨nix", "heynixai")

    fun isWake(text: String): Boolean {
        val norm = text.lowercase().filter { it.isLetterOrDigit() }
        if (norm.isEmpty()) return false
        if (norm in exact) return true
        return norm.length <= 40 && prefixes.any { norm.startsWith(it) }
    }
}
