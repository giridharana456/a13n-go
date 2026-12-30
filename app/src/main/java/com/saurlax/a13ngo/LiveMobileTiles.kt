package com.saurlax.a13ngo

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

internal const val ACTION_LIVE_MOBILE = "com.saurlax.a13ngo.action.LIVE_MOBILE"
internal const val ACTION_INBOX = "com.saurlax.a13ngo.action.INBOX"

@SuppressLint("StartActivityAndCollapseDeprecated")
private fun openLiveMobile(context: Context, service: TileService? = null) {
    val launch = Intent(context, MainActivity::class.java)
        .setAction(ACTION_LIVE_MOBILE)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    if (service == null) {
        context.startActivity(launch)
        return
    }
    if (Build.VERSION.SDK_INT >= 34) {
        val pending = PendingIntent.getActivity(
            context, 1, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        service.startActivityAndCollapse(pending)
    } else {
        @Suppress("DEPRECATION")
        service.startActivityAndCollapse(launch)
    }
}

abstract class LiveTileService : TileService() {
    private val listener: () -> Unit = { update() }

    override fun onStartListening() {
        super.onStartListening()
        LiveAvatarState.addListener(listener)
        update()
    }

    override fun onStopListening() {
        LiveAvatarState.removeListener(listener)
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val action = Runnable { onTileClick() }
        if (isLocked) unlockAndRun(action) else action.run()
    }

    private fun update() {
        val tile = qsTile ?: return
        tile.label = getString(labelRes())
        val active = LiveAvatarState.active
        val state = if (active && activeState()) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.state = state
        tile.subtitle = getString(subtitleRes())
        tile.updateTile()
    }

    protected abstract fun labelRes(): Int
    protected abstract fun subtitleRes(): Int
    protected abstract fun activeState(): Boolean
    protected abstract fun onTileClick()
}

class LiveMobileTileService : LiveTileService() {
    override fun labelRes() = R.string.tile_live

    override fun subtitleRes(): Int = when {
        !LiveAvatarState.active -> R.string.tile_live_start
        LiveAvatarState.paused -> R.string.mobile_resume
        else -> R.string.mobile_pause
    }

    override fun activeState() = !LiveAvatarState.paused

    override fun onTileClick() {
        if (LiveAvatarState.active) LiveAvatarState.requestTogglePause() else openLiveMobile(this, this)
    }
}

class EndLiveMobileTileService : LiveTileService() {
    override fun labelRes() = R.string.tile_end

    override fun subtitleRes(): Int = if (LiveAvatarState.active) R.string.tile_live_start else R.string.tile_live_start

    override fun activeState() = LiveAvatarState.active

    override fun onTileClick() {
        if (LiveAvatarState.active) LiveAvatarState.requestStop() else openLiveMobile(this, this)
    }
}
