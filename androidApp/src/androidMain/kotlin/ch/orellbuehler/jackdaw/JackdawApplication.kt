package ch.orellbuehler.jackdaw

import android.app.Application
import android.util.Log
import ch.orellbuehler.jackdaw.db.DatabaseDriverFactory
import ch.orellbuehler.jackdaw.ui.widget.WidgetDriver
import ch.orellbuehler.jackdaw.ui.widget.WidgetRefresh
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class JackdawApplication : Application() {
    val sdk: JackdawSdk by lazy { JackdawSdk(DatabaseDriverFactory(this)) }

    private val scope =
        CoroutineScope(
            SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.w("Jackdaw", "background work failed", e) },
        )

    val widgets: WidgetDriver by lazy {
        WidgetDriver(scope, { sdk.observeWidgetSnapshot() }) { WidgetRefresh.publish(this, it) }
    }

    override fun onCreate() {
        super.onCreate()
        syncWidgets()
    }

    fun syncWidgets() {
        widgets.sync(WidgetRefresh.hasWidgets(this))
    }
}
