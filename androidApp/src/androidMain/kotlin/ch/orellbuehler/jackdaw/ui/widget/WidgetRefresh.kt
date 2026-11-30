package ch.orellbuehler.jackdaw.ui.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.glance.appwidget.updateAll
import ch.orellbuehler.jackdaw.JackdawSdk
import ch.orellbuehler.jackdaw.store.WidgetSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

object WidgetRefresh {
    const val ACTION_REFRESH = "ch.orellbuehler.jackdaw.widget.REFRESH"
    private const val WINDOW_MS = 10 * 60_000L
    private const val TAG = "JackdawWidget"

    fun watch(
        context: Context,
        sdk: JackdawSdk,
        scope: CoroutineScope,
    ) {
        val app = context.applicationContext
        scope.launch {
            sdk.observeWidgetSnapshot().collect {
                try {
                    JackdawWidget().updateAll(app)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "widget update failed", e)
                }
            }
        }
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
