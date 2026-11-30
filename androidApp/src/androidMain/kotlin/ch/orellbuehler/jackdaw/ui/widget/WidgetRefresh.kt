package ch.orellbuehler.jackdaw.ui.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import ch.orellbuehler.jackdaw.store.WidgetSnapshot

object WidgetRefresh {
    const val ACTION_REFRESH = "ch.orellbuehler.jackdaw.widget.REFRESH"
    private const val WINDOW_MS = 10 * 60_000L

    fun hasWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context) ?: return false
        return manager.getAppWidgetIds(ComponentName(context, JackdawWidgetReceiver::class.java)).isNotEmpty()
    }

    suspend fun publish(
        context: Context,
        snapshot: WidgetSnapshot,
    ) {
        schedule(context, snapshot)
        JackdawWidget().updateAll(context)
    }

    fun schedule(
        context: Context,
        snapshot: WidgetSnapshot,
    ) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        alarms.setWindow(AlarmManager.RTC, nextRefreshAt(snapshot, System.currentTimeMillis()), WINDOW_MS, refreshIntent(context))
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(refreshIntent(context))
    }

    private fun refreshIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, JackdawWidgetReceiver::class.java).setAction(ACTION_REFRESH),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
