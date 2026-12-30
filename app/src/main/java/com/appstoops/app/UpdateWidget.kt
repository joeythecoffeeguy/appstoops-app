package com.appstoops.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.orion.store.OrionActivity
import com.orion.store.R
import com.orion.store.ui.Store

/**
 * The small home-screen tile: "3 updates ready" or "All up to date". It shows the count the store last worked out,
 * so it never waits for the network.
 * It keeps the class name the AppStoops app had before this one, so a tile already on someone's home screen stays there.
 */
class UpdateWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { ids.forEach { runCatching { m.updateAppWidget(it, views(c)) } } }

    companion object {
        /** [n] updates waiting; below zero when the store has not looked yet. */
        fun headline(c: Context, n: Int): String = when {
            n < 0 -> c.getString(R.string.widget_check)
            n == 0 -> c.getString(R.string.widget_none)
            n == 1 -> c.getString(R.string.widget_one)
            else -> c.getString(R.string.widget_many, n)
        }

        fun views(c: Context): RemoteViews {
            val n = runCatching { Store.init(c.applicationContext); Store.settings.value.widgetUpdates }.getOrDefault(-1)
            return RemoteViews(c.packageName, R.layout.widget).apply {
                setTextViewText(R.id.w_head, headline(c, n))
                setTextColor(R.id.w_head, c.getColor(if (n > 0) R.color.widget_accent else R.color.widget_text))
                setTextViewText(R.id.w_sub, c.getString(if (n > 0) R.string.widget_tap_update else R.string.widget_tap_open))
                setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(c, 77, Intent(c, OrionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
        }

        /** Redraws every tile on the home screen. A widget problem must never break the app. */
        fun refresh(c: Context) {
            runCatching { val m = AppWidgetManager.getInstance(c); m.getAppWidgetIds(ComponentName(c, UpdateWidget::class.java)).forEach { m.updateAppWidget(it, views(c)) } }
        }
    }
}
