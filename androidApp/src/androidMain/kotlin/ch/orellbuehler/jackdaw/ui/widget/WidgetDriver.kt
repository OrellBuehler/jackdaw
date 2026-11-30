package ch.orellbuehler.jackdaw.ui.widget

import android.util.Log
import ch.orellbuehler.jackdaw.store.WidgetSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class WidgetDriver(
    private val scope: CoroutineScope,
    private val snapshots: () -> Flow<WidgetSnapshot>,
    private val publish: suspend (WidgetSnapshot) -> Unit,
) {
    private val current = MutableStateFlow<WidgetSnapshot?>(null)
    private var job: Job? = null

    val latest: StateFlow<WidgetSnapshot?> = current

    val running: Boolean
        @Synchronized get() = job?.isActive == true

    @Synchronized
    fun sync(hasWidgets: Boolean) {
        if (!hasWidgets) {
            job?.cancel()
            job = null
            current.value = null
            return
        }
        if (job?.isActive == true) return
        job = scope.launch { collect() }
    }

    private suspend fun collect() {
        try {
            snapshots().collect { snapshot ->
                current.value = snapshot
                try {
                    publish(snapshot)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "widget update failed", e)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "widget snapshots failed", e)
        }
    }

    private companion object {
        const val TAG = "JackdawWidget"
    }
}
