package ch.orellbuehler.jackdaw

import android.app.Application
import ch.orellbuehler.jackdaw.db.DatabaseDriverFactory
import ch.orellbuehler.jackdaw.ui.widget.WidgetRefresh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class JackdawApplication : Application() {
    val sdk: JackdawSdk by lazy { JackdawSdk(DatabaseDriverFactory(this)) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        WidgetRefresh.watch(this, sdk, scope)
    }
}
