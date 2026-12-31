package com.saurlax.a13ngo

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.sqrt

/** Floating, movable avatar bubble with a live speech bubble, text input and a hold-to-open action row. */
class FloatingAvatarService : Service() {
    companion object {
        const val SNOOZE_MS = 60 * 60 * 1000L
        private const val REMINDER_MS = 45 * 60 * 1000L
        private const val NOTIFICATION_CHANNEL = "floating_avatar"
        private const val ACTION_SHOW = "com.saurlax.a13ngo.action.FLOATING_SHOW"
        private const val ACTION_SNOOZE = "com.saurlax.a13ngo.action.FLOATING_SNOOZE"
        private const val ACTION_GHOST = "com.saurlax.a13ngo.action.FLOATING_GHOST"
        private const val ACTION_GHOST_ON = "com.saurlax.a13ngo.action.FLOATING_GHOST_ON"
        private const val ACTION_GHOST_OFF = "com.saurlax.a13ngo.action.FLOATING_GHOST_OFF"

        fun start(context: Context) {
            launch(context, null)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingAvatarService::class.java))
        }

        fun snooze(context: Context) {
            launch(context, ACTION_SNOOZE)
        }

        fun showNow(context: Context) {
            launch(context, ACTION_SHOW)
        }

        fun syncGhost(context: Context) {
            launch(context, ACTION_GHOST)
        }

        private fun launch(context: Context, action: String?) {
            try {
                context.startForegroundService(Intent(context, FloatingAvatarService::class.java).setAction(action))
            } catch (_: RuntimeException) {
                // The activity is no longer in the foreground.
            }
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var root: LinearLayout
    private lateinit var avatar: FloatingAvatarView
    private lateinit var bubble: TextView
    private lateinit var panel: LinearLayout
    private lateinit var actions: HorizontalScrollView
    private lateinit var input: EditText
    private lateinit var pauseButton: Button
    private lateinit var pauseAction: Button
    private var expanded = false
    private var hidden = false
    private var bubbleText = ""
    private var bubbleDismissed: String? = null
    private var downRawX = 0f
    private var downRawY = 0f
    private var bubbleDownX = 0f
    private var bubbleDownY = 0f
    private var startX = 0
    private var startY = 0
    private var moved = false
    private var bubbleMoved = false
    private var longPressed = false
    private var lastTap = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val listener: () -> Unit = { handler.post { refresh() } }
    /** Locking the phone pauses cross-app control: Nix never taps behind the lock screen. */
    private val lockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF &&
                AvatarPrefs.load(context).stopOnLock &&
                LiveAvatarState.active && !LiveAvatarState.paused) {
                LiveAvatarState.requestTogglePause()
            }
        }
    }
    private val longPress = Runnable {
        if (!::root.isInitialized) return@Runnable
        lastTap = 0L
        longPressed = true
        if (expanded) setExpanded(false)
        actions.visibility = View.VISIBLE
        avatar.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        root.post { clampPosition() }
    }
    private val singleTap = Runnable {
        if (actions.visibility == View.VISIBLE) actions.visibility = View.GONE else setExpanded(!expanded)
    }
    private val showTask = Runnable { restoreAfterSnooze() }
    private var localBubble = ""
    private var localUntil = 0L
    private var lastReminderAt = SystemClock.uptimeMillis()
    private var reminderIndex = 0
    private val clearLocal = Runnable {
        if (SystemClock.uptimeMillis() >= localUntil) {
            localBubble = ""
            refresh()
        }
    }
    private val reminderTick = object : Runnable {
        override fun run() {
            checkReminder()
            handler.postDelayed(this, 60_000L)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radiusDp: Float): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusDp * resources.displayMetrics.density
        setColor(color)
    }

    private fun round(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    private fun actionButton(label: Int, onClick: () -> Unit): Button = Button(this).apply {
        text = getString(label)
        textSize = 9f
        maxLines = 2
        isAllCaps = false
        minWidth = 0
        minimumWidth = 0
        minHeight = 0
        minimumHeight = 0
        setPadding(0, 0, 0, 0)
        setTextColor(Color.WHITE)
        background = round(0xE62D2940.toInt())
        layoutParams = LinearLayout.LayoutParams(dp(50), dp(50)).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
        setOnClickListener { onClick() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(NOTIFICATION_CHANNEL, getString(R.string.avatar_floating), NotificationManager.IMPORTANCE_LOW),
        )
        val notification = buildNotification(AvatarPrefs.isGhost(this))
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1001, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1001, notification)
        }
        windowManager = getSystemService(WindowManager::class.java)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        bubble = TextView(this).apply {
            maxWidth = dp(248)
            maxLines = 6
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(0xE61E1B2E.toInt(), 16f)
            visibility = View.GONE
        }
        actions = HorizontalScrollView(this).apply {
            visibility = View.GONE
            isHorizontalScrollBarEnabled = false
        }
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actionRow.addView(actionButton(R.string.avatar_action_chat) {
            actions.visibility = View.GONE
            setExpanded(true)
        })
        pauseAction = actionButton(R.string.mobile_pause) { LiveAvatarState.requestTogglePause() }
        actionRow.addView(pauseAction)
        actionRow.addView(actionButton(R.string.avatar_action_look) {
            val settings = AvatarPrefs.load(this)
            val next = AvatarStyle.entries[(settings.style.ordinal + 1) % AvatarStyle.entries.size]
            val matching = AvatarPersona.entries.firstOrNull { it.style == next }
            AvatarPrefs.save(this, settings.copy(style = next, persona = matching ?: settings.persona))
            refresh()
        })
        actionRow.addView(actionButton(R.string.avatar_action_tickle) { avatar.tickle() })
        actionRow.addView(actionButton(R.string.avatar_action_dance) { avatar.dance() })
        actionRow.addView(actionButton(R.string.avatar_action_size) {
            val sizes = floatArrayOf(0.75f, 1f, 1.3f, 1.6f)
            val settings = AvatarPrefs.load(this)
            val next = sizes.firstOrNull { it > settings.avatarSize + 0.01f } ?: sizes[0]
            AvatarPrefs.save(this, settings.copy(avatarSize = next))
            refresh()
            root.post { clampPosition() }
        })
        actionRow.addView(actionButton(R.string.avatar_action_hide_hour) { snooze() })
        actionRow.addView(actionButton(R.string.voice_end) {
            actions.visibility = View.GONE
            LiveAvatarState.requestStop()
        })
        actions.addView(actionRow)
        avatar = FloatingAvatarView(this).apply { layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)) }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rounded(0xE61E1B2E.toInt(), 18f)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(250), LinearLayout.LayoutParams.WRAP_CONTENT)
            setOnClickListener { }
        }
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        input = EditText(this).apply {
            hint = getString(R.string.avatar_chat_hint)
            setHintTextColor(0xFFB9B4C8.toInt())
            setTextColor(Color.WHITE)
            textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEND
            maxLines = 1
            setSingleLine(true)
            background = rounded(0xFF2D2940.toInt(), 14f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendInput()
                    true
                } else false
            }
        }
        val sendButton = Button(this).apply {
            text = getString(R.string.avatar_send)
            textSize = 12f
            setOnClickListener { sendInput() }
        }
        inputRow.addView(input)
        inputRow.addView(sendButton)
        panel.addView(inputRow)
        val controlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pauseButton = Button(this).apply {
            textSize = 12f
            setOnClickListener { LiveAvatarState.requestTogglePause() }
        }
        val hideButton = Button(this).apply {
            text = getString(R.string.avatar_hide)
            textSize = 12f
            setOnClickListener { snooze() }
        }
        val endButton = Button(this).apply {
            text = getString(R.string.live_end)
            textSize = 12f
            setOnClickListener { LiveAvatarState.requestStop() }
        }
        controlRow.addView(pauseButton)
        controlRow.addView(hideButton)
        controlRow.addView(endButton)
        panel.addView(controlRow)

        root.addView(bubble, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.END
            bottomMargin = dp(4)
        })
        root.addView(actions, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.END
            bottomMargin = dp(4)
        })
        root.addView(avatar)
        root.addView(panel)

        bubble.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    bubbleDownX = event.rawX
                    bubbleDownY = event.rawY
                    bubbleMoved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (bubbleDownY - event.rawY > dp(24)) {
                        dismissBubble()
                    } else if (abs(event.rawX - bubbleDownX) > dp(8)) {
                        bubbleMoved = true
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!bubbleMoved && event.actionMasked == MotionEvent.ACTION_UP) openLive()
                    true
                }
                else -> true
            }
        }

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        avatar.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    if (moved) snapToEdge()
                    longPressed = false
                    handler.removeCallbacks(singleTap)
                    handler.removeCallbacks(longPress)
                    handler.postDelayed(longPress, 450)
                    gazeFrom(event)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && (abs(dx) > slop || abs(dy) > slop)) {
                        moved = true
                        handler.removeCallbacks(longPress)
                    }
                    if (moved) {
                        val metrics = resources.displayMetrics
                        params.x = (startX + dx.toInt()).coerceIn(0, (metrics.widthPixels - root.width).coerceAtLeast(0))
                        params.y = (startY + dy.toInt()).coerceIn(0, (metrics.heightPixels - root.height).coerceAtLeast(0))
                        windowManager.updateViewLayout(root, params)
                    }
                    gazeFrom(event)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPress)
                    avatar.look(0f, 0f)
                    if (!moved && !longPressed && event.actionMasked == MotionEvent.ACTION_UP) {
                        avatar.pat()
                        val now = SystemClock.uptimeMillis()
                        if (now - lastTap < ViewConfiguration.getDoubleTapTimeout()) {
                            handler.removeCallbacks(singleTap)
                            lastTap = 0L
                            openLive()
                        } else {
                            lastTap = now
                            handler.postDelayed(singleTap, ViewConfiguration.getDoubleTapTimeout().toLong())
                        }
                    }
                    longPressed = false
                    true
                }
                else -> true
            }
        }
        try {
            windowManager.addView(root, params)
        } catch (_: SecurityException) {
            stopSelf()
            return
        }
        LiveAvatarState.addListener(listener)
        registerReceiver(lockReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        root.post {
            val metrics = resources.displayMetrics
            params.x = (metrics.widthPixels - root.width - dp(8)).coerceAtLeast(0)
            params.y = (metrics.heightPixels * 0.28f).toInt()
            windowManager.updateViewLayout(root, params)
        }
        val remaining = AvatarPrefs.hiddenUntil(this) - System.currentTimeMillis()
        if (remaining > 0) {
            hidden = true
            root.visibility = View.INVISIBLE
            handler.postDelayed(showTask, remaining)
        }
        applyGhost()
        handler.postDelayed(reminderTick, 60_000L)
        refresh()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this) || (!::root.isInitialized)) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_SHOW -> {
                AvatarPrefs.showNow(this)
                handler.removeCallbacks(showTask)
                hidden = false
                root.visibility = View.VISIBLE
            }
            ACTION_SNOOZE -> snooze()
            ACTION_GHOST -> applyGhost()
            ACTION_GHOST_ON -> {
                AvatarPrefs.setGhost(this, true)
                applyGhost()
            }
            ACTION_GHOST_OFF -> {
                AvatarPrefs.setGhost(this, false)
                applyGhost()
            }
        }
        refresh()
        return START_NOT_STICKY
    }

    private fun restoreAfterSnooze() {
        if (!LiveAvatarState.active) {
            stopSelf()
            return
        }
        if (AvatarPrefs.hiddenUntil(this) > System.currentTimeMillis()) return
        hidden = false
        root.visibility = View.VISIBLE
        refresh()
    }

    private fun snooze() {
        actions.visibility = View.GONE
        setExpanded(false)
        actions.visibility = View.GONE
        AvatarPrefs.hideFor(this, SNOOZE_MS)
        hidden = true
        root.visibility = View.INVISIBLE
        handler.removeCallbacks(showTask)
        handler.postDelayed(showTask, SNOOZE_MS)
    }

    private fun dismissBubble() {
        bubbleDismissed = bubbleText
        bubble.animate().cancel()
        bubble.visibility = View.GONE
    }

    private fun openLive() {
        actions.visibility = View.GONE
        val launch = Intent(this, MainActivity::class.java)
            .setAction(ACTION_LIVE_MOBILE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        try {
            startActivity(launch)
        } catch (_: RuntimeException) {
            // The activity could not be opened from this context.
        }
    }

    /** After a drag the avatar sticks to the nearer side of the screen (DSH-Mobile-style edge hug). */
    private fun snapToEdge() {
        val metrics = resources.displayMetrics
        val left = dp(12)
        val right = metrics.widthPixels - root.width - dp(12)
        params.x = if (params.x + root.width / 2 < metrics.widthPixels / 2) left else right
        clampPosition()
    }

    private fun clampPosition() {
        val metrics = resources.displayMetrics
        if (root.width <= 0 || root.height <= 0) return
        params.x = params.x.coerceIn(0, (metrics.widthPixels - root.width).coerceAtLeast(0))
        params.y = params.y.coerceIn(0, (metrics.heightPixels - root.height).coerceAtLeast(0))
        windowManager.updateViewLayout(root, params)
    }

    private fun setExpanded(value: Boolean) {
        if (expanded == value) return
        expanded = value
        val imm = getSystemService(InputMethodManager::class.java)
        panel.visibility = if (value) View.VISIBLE else View.GONE
        if (value) {
            actions.visibility = View.GONE
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            windowManager.updateViewLayout(root, params)
            input.requestFocus()
            input.post { imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT) }
        } else {
            imm?.hideSoftInputFromWindow(input.windowToken, 0)
            input.clearFocus()
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            windowManager.updateViewLayout(root, params)
        }
        root.post { clampPosition() }
        refresh()
    }

    private fun sendInput() {
        val text = input.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        if (NixWake.isWake(text)) {
            input.setText("")
            showLocalBubble(getString(R.string.nix_wake_reply), 6000L)
            avatar.pat()
            return
        }
        if (LiveAvatarState.send(text)) {
            input.setText("")
        } else {
            bubble.text = getString(R.string.avatar_send_failed)
            bubble.visibility = View.VISIBLE
        }
    }

    private fun refresh() {
        if (!LiveAvatarState.active) {
            stopSelf()
            return
        }
        val settings = AvatarPrefs.load(this)
        val state = LiveAvatarState.state
        avatar.update(settings.style, state, LiveAvatarState.tone, settings.motion)
        val box = dp((84 * settings.avatarSize).toInt())
        if (avatar.layoutParams.width != box) {
            avatar.layoutParams = LinearLayout.LayoutParams(box, box)
        }
        val text = when {
            LiveAvatarState.errorText != null -> LiveAvatarState.errorText.orEmpty()
            localBubble.isNotBlank() && SystemClock.uptimeMillis() < localUntil -> localBubble
            settings.quiet -> ""
            LiveAvatarState.reply.isNotBlank() -> LiveAvatarState.reply
            expanded -> LiveAvatarState.userText
            state != AvatarState.Idle && state != AvatarState.Listening ->
                if (LiveAvatarState.toolName.isNotBlank()) getString(R.string.avatar_bubble_tool, LiveAvatarState.toolName)
                else getString(state.label)
            else -> ""
        }
        if (text != bubbleText) {
            bubbleText = text
            if (bubbleDismissed != text) bubbleDismissed = null
        }
        val show = text.isNotBlank() && text != bubbleDismissed && !hidden
        if (show) {
            if (bubble.visibility != View.VISIBLE) {
                bubble.text = text
                bubble.visibility = View.VISIBLE
                bubble.animate().cancel()
                bubble.scaleX = 0.85f
                bubble.scaleY = 0.85f
                bubble.alpha = 0f
                bubble.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(170).start()
            } else if (bubble.text.toString() != text) {
                bubble.text = text
            }
        } else {
            bubble.visibility = View.GONE
        }
        pauseButton.text = getString(if (LiveAvatarState.paused) R.string.mobile_resume else R.string.mobile_pause)
        pauseAction.text = pauseButton.text
        if (::params.isInitialized) {
            val ghostOn = (params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0
            if (AvatarPrefs.isGhost(this) != ghostOn) applyGhost()
        }
    }

    private fun gazeFrom(event: MotionEvent) {
        val w = avatar.width.coerceAtLeast(1)
        val h = avatar.height.coerceAtLeast(1)
        avatar.look(event.x / w * 2f - 1f, event.y / h * 2f - 1f)
    }

    private fun showLocalBubble(text: String, millis: Long = 9000L) {
        if (text.isBlank()) return
        localBubble = text
        localUntil = SystemClock.uptimeMillis() + millis
        bubbleDismissed = null
        handler.removeCallbacks(clearLocal)
        handler.postDelayed(clearLocal, millis)
        refresh()
    }

    private fun checkReminder() {
        if (!LiveAvatarState.active) return
        val settings = AvatarPrefs.load(this)
        if (!settings.breakReminders || settings.quiet || hidden || settings.ghost || expanded) return
        val now = SystemClock.uptimeMillis()
        if (now - lastReminderAt < REMINDER_MS) return
        lastReminderAt = now
        val label = when (reminderIndex % 3) {
            0 -> R.string.reminder_break_1
            1 -> R.string.reminder_break_2
            else -> R.string.reminder_break_3
        }
        reminderIndex++
        showLocalBubble(getString(label), 12000L)
        avatar.pat()
    }

    private fun buildNotification(ghost: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val toggle = PendingIntent.getService(
            this, 2,
            Intent(this, FloatingAvatarService::class.java).setAction(if (ghost) ACTION_GHOST_OFF else ACTION_GHOST_ON),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, NOTIFICATION_CHANNEL)
            .setSmallIcon(R.drawable.ic_live_notice)
            .setContentTitle(getString(R.string.live_avatar))
            .setContentText(getString(if (ghost) R.string.avatar_ghost_on_action else R.string.avatar_floating_hint))
            .setContentIntent(open)
            .addAction(0, getString(if (ghost) R.string.avatar_ghost_on_action else R.string.avatar_ghost_off_action), toggle)
            .setOngoing(true)
            .build()
    }

    private fun applyGhost() {
        if (!::params.isInitialized || !::root.isInitialized) return
        val ghost = AvatarPrefs.isGhost(this)
        if (ghost) {
            if (expanded) setExpanded(false)
            if (::actions.isInitialized) actions.visibility = View.GONE
        }
        val flags = if (ghost) params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        else params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        if (params.flags != flags) {
            params.flags = flags
            try {
                windowManager.updateViewLayout(root, params)
            } catch (_: IllegalArgumentException) {
                // The window was already removed.
            }
        }
        getSystemService(NotificationManager::class.java)?.notify(1001, buildNotification(ghost))
    }

    override fun onDestroy() {
        LiveAvatarState.removeListener(listener)
        runCatching { unregisterReceiver(lockReceiver) }
        handler.removeCallbacksAndMessages(null)
        if (::root.isInitialized) {
            try {
                windowManager.removeView(root)
            } catch (_: IllegalArgumentException) {
                // The window was already removed.
            }
        }
        super.onDestroy()
    }
}

private class FloatingAvatarView(context: Context) : View(context) {
    private var style = AvatarStyle.Muse
    private var state = AvatarState.Idle
    private var tone = AvatarTone.Calm
    private var motion = AvatarMotion()
    private var time = 1_000L
    private var gazeX = 0f
    private var gazeY = 0f
    private var gazeTargetX = 0f
    private var gazeTargetY = 0f
    private var petStart = 0L
    private var spinStart = 0L
    private var tickleStart = 0L
    private var danceStart = 0L
    private var lastShake = 0L
    private var gravityX = 0f
    private var gravityY = 0f
    private var gravityZ = 0f
    private val sensors: SensorManager? by lazy {
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }
    private val shake = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]
            gravityX = gravityX * 0.8f + x * 0.2f
            gravityY = gravityY * 0.8f + y * 0.2f
            gravityZ = gravityZ * 0.8f + z * 0.2f
            val dx = x - gravityX
            val dy = y - gravityY
            val dz = z - gravityZ
            val linear = sqrt(dx * dx + dy * dy + dz * dz)
            val now = SystemClock.uptimeMillis()
            if (linear > 24f && now - lastShake > 1600L) {
                lastShake = now
                spin()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            time = now
            gazeX += (gazeTargetX - gazeX) * 0.3f
            gazeY += (gazeTargetY - gazeY) * 0.3f
            if (abs(gazeX - gazeTargetX) < 0.01f) gazeX = gazeTargetX
            if (abs(gazeY - gazeTargetY) < 0.01f) gazeY = gazeTargetY
            invalidate()
            if (animating(now)) postOnAnimation(this)
        }
    }

    private fun petActive(now: Long) = now - petStart in 0..1200L
    private fun spinActive(now: Long) = now - spinStart in 0..900L
    private fun tickleActive(now: Long) = now - tickleStart in 0..1400L
    private fun danceActive(now: Long) = now - danceStart in 0..2400L
    private fun gazeActive() = gazeX != gazeTargetX || gazeY != gazeTargetY
    private fun animating(now: Long = SystemClock.uptimeMillis()): Boolean =
        !motion.reduceMotion && (state != AvatarState.Idle || motion.idleAnimation || petActive(now) || spinActive(now) ||
            tickleActive(now) || danceActive(now) || gazeActive())

    fun update(style: AvatarStyle, state: AvatarState, tone: AvatarTone, motion: AvatarMotion) {
        this.style = style
        this.state = state
        this.tone = tone
        this.motion = motion
        removeCallbacks(tick)
        val now = SystemClock.uptimeMillis()
        if (animating(now)) postOnAnimation(tick) else {
            time = 1_000L
            gazeX = 0f
            gazeY = 0f
            gazeTargetX = 0f
            gazeTargetY = 0f
            invalidate()
        }
    }

    fun pat() {
        if (motion.reduceMotion) return
        petStart = SystemClock.uptimeMillis()
        kick()
    }

    fun spin() {
        if (motion.reduceMotion) return
        spinStart = SystemClock.uptimeMillis()
        kick()
    }

    fun tickle() {
        if (motion.reduceMotion) return
        tickleStart = SystemClock.uptimeMillis()
        kick()
    }

    fun dance() {
        if (motion.reduceMotion) return
        danceStart = SystemClock.uptimeMillis()
        kick()
    }

    fun look(x: Float, y: Float) {
        if (motion.reduceMotion) return
        gazeTargetX = x.coerceIn(-1f, 1f)
        gazeTargetY = y.coerceIn(-1f, 1f)
        kick()
    }

    private fun kick() {
        removeCallbacks(tick)
        postOnAnimation(tick)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensor ->
            sensors?.registerListener(shake, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        if (animating()) postOnAnimation(tick)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        sensors?.unregisterListener(shake)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        val petAge = if (petStart > 0L) (now - petStart) / 1000f else -1f
        val spinAge = if (spinStart > 0L) (now - spinStart) / 1000f else -1f
        val tickleAge = if (tickleStart > 0L) (now - tickleStart) / 1000f else -1f
        val danceAge = if (danceStart > 0L) (now - danceStart) / 1000f else -1f
        AvatarRenderer.draw(
            canvas, width.toFloat(), height.toFloat(), style, state, tone, time, motion,
            gazeX = gazeX, gazeY = gazeY, petAge = petAge, spinAge = spinAge,
            tickleAge = tickleAge, danceAge = danceAge,
        )
    }
}
