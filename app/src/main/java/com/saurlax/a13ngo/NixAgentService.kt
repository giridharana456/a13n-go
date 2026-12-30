package com.saurlax.a13ngo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.saurlax.a13ngo.mobile.VoiceSession

/**
 * Keeps the Nix AI task running while the app is in the background and shows
 * live progress ("Thinking…", "Working on your phone: tap") in a notification.
 */
class NixAgentService : Service() {
    private val listener: () -> Unit = { publish() }
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.nix_notice_channel), NotificationManager.IMPORTANCE_LOW),
        )
        LiveAvatarState.addListener(listener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_END) {
            LiveAvatarState.requestStop()
            if (!LiveAvatarState.active) finish()
            return START_NOT_STICKY
        }
        val notice = build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTICE, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTICE, notice)
        }
        started = true
        return START_STICKY
    }

    override fun onDestroy() {
        LiveAvatarState.removeListener(listener)
        started = false
        super.onDestroy()
    }

    private fun finish() {
        started = false
        stopSelf()
    }

    private fun publish() {
        if (!started) return
        if (!LiveAvatarState.active) {
            finish()
            return
        }
        getSystemService(NotificationManager::class.java)?.notify(NOTICE, build())
    }

    private fun build(): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply { action = ACTION_LIVE_MOBILE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val end = PendingIntent.getService(
            this, 3,
            Intent(this, NixAgentService::class.java).setAction(ACTION_END),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val state = LiveAvatarState.state
        val status = when {
            LiveAvatarState.paused -> getString(R.string.mobile_paused)
            state == AvatarState.Thinking || LiveAvatarState.work == VoiceSession.Work.THINKING ->
                getString(R.string.nix_notice_thinking)
            LiveAvatarState.toolName.isNotBlank() ->
                getString(R.string.nix_notice_working, LiveAvatarState.toolName)
            state == AvatarState.Acting -> getString(R.string.nix_notice_working_generic)
            state == AvatarState.Speaking -> getString(R.string.avatar_state_speaking)
            state == AvatarState.Listening -> getString(R.string.avatar_state_listening)
            else -> getString(R.string.nix_notice_ready)
        }
        val builder = if (Build.VERSION.SDK_INT >= 31) {
            Notification.Builder(this, CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(if (LiveAvatarState.work == VoiceSession.Work.IDLE) R.drawable.a13n_logo else R.drawable.ic_live_notice)
            .setContentTitle(getString(R.string.live_avatar))
            .setContentText(status)
            .setContentIntent(open)
            .addAction(0, getString(R.string.voice_end), end)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .build()
    }

    companion object {
        private const val CHANNEL = "nix_agent"
        private const val NOTICE = 1002
        private const val ACTION_END = "com.saurlax.a13ngo.action.AGENT_END"

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, NixAgentService::class.java))
            } catch (_: IllegalStateException) {
                // The app is not in a state that allows foreground services right now.
            }
        }

        fun shut(context: Context) {
            context.stopService(Intent(context, NixAgentService::class.java))
        }
    }
}
