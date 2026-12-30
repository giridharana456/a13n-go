package com.saurlax.a13ngo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Home-screen widget: tap to open Nix AI Live and chat with Nix. */
class NixWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { id -> manager.updateAppWidget(id, views(context)) }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, NixWidgetProvider::class.java))
        ids.forEach { id -> manager.updateAppWidget(id, views(context)) }
    }

    private fun views(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_nix)
        val open = Intent(context, MainActivity::class.java).apply {
            action = ACTION_LIVE_MOBILE
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pending = PendingIntent.getActivity(
            context,
            0,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.nix_widget_root, pending)
        views.setOnClickPendingIntent(R.id.nix_widget_ask, pending)
        val live = LiveAvatarState.active
        views.setTextViewText(
            R.id.nix_widget_status,
            context.getString(if (live) R.string.widget_nix_live else R.string.widget_nix_idle),
        )
        return views
    }
}
