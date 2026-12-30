package com.saurlax.a13ngo

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PixelFormat
import android.content.pm.ServiceInfo
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/** Floating, movable avatar bubble with a live speech bubble and text input. */
class FloatingAvatarService : Service() {
    companion object {
        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, FloatingAvatarService::class.java))
            } catch (_: RuntimeException) {
                // The activity is no longer in the foreground.
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingAvatarService::class.java))
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var root: LinearLayout
    private lateinit var avatar: FloatingAvatarView
    private lateinit var bubble: TextView
    private lateinit var panel: LinearLayout
    private lateinit var input: EditText
    private lateinit var pauseButton: Button
    private var expanded = false
    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0
    private var startY = 0
    private var moved = false
    private val handler = Handler(Looper.getMainLooper())
    private val listener: () -> Unit = { handler.post { refresh() } }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radiusDp: Float): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusDp * resources.displayMetrics.density
        setColor(color)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        val channelId = "floating_avatar"
        val notifications = getSystemService(NotificationManager::class.java)
        notifications?.createNotificationChannel(
            NotificationChannel(channelId, getString(R.string.avatar_floating), NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_live_notice)
            .setContentTitle(getString(R.string.live_avatar))
            .setContentText(getString(R.string.avatar_floating_hint))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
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
            setOnClickListener { stopSelf() }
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
        root.addView(avatar)
        root.addView(panel)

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
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && (abs(dx) > slop || abs(dy) > slop)) moved = true
                    if (moved) {
                        val metrics = resources.displayMetrics
                        params.x = (startX + dx.toInt()).coerceIn(0, (metrics.widthPixels - root.width).coerceAtLeast(0))
                        params.y = (startY + dy.toInt()).coerceIn(0, (metrics.heightPixels - root.height).coerceAtLeast(0))
                        windowManager.updateViewLayout(root, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!moved && event.actionMasked == MotionEvent.ACTION_UP) setExpanded(!expanded)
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
        root.post {
            val metrics = resources.displayMetrics
            params.x = (metrics.widthPixels - root.width - dp(8)).coerceAtLeast(0)
            params.y = (metrics.heightPixels * 0.28f).toInt()
            windowManager.updateViewLayout(root, params)
        }
        refresh()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this) || (!::root.isInitialized)) {
            stopSelf()
            return START_NOT_STICKY
        }
        refresh()
        return START_NOT_STICKY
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
        val text = when {
            LiveAvatarState.errorText != null -> LiveAvatarState.errorText.orEmpty()
            LiveAvatarState.reply.isNotBlank() -> LiveAvatarState.reply
            expanded -> LiveAvatarState.userText
            state != AvatarState.Idle && state != AvatarState.Listening -> getString(state.label)
            else -> ""
        }
        bubble.text = text
        bubble.visibility = if (text.isNotBlank()) View.VISIBLE else View.GONE
        pauseButton.text = getString(if (LiveAvatarState.paused) R.string.mobile_resume else R.string.mobile_pause)
    }

    override fun onDestroy() {
        LiveAvatarState.removeListener(listener)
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
    private val tick = object : Runnable {
        override fun run() {
            time = SystemClock.uptimeMillis()
            invalidate()
            if (animating()) postOnAnimation(this)
        }
    }

    private fun animating(): Boolean =
        !motion.reduceMotion && (state != AvatarState.Idle || motion.idleAnimation)

    fun update(style: AvatarStyle, state: AvatarState, tone: AvatarTone, motion: AvatarMotion) {
        this.style = style
        this.state = state
        this.tone = tone
        this.motion = motion
        removeCallbacks(tick)
        if (animating()) postOnAnimation(tick) else {
            time = 1_000L
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (animating()) postOnAnimation(tick)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        AvatarRenderer.draw(canvas, width.toFloat(), height.toFloat(), style, state, tone, time, motion)
    }
}
