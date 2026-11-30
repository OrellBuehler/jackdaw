package ch.orellbuehler.jackdaw.ui.widget

import ch.orellbuehler.jackdaw.store.WidgetSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class WidgetDriverTest {
    private fun snapshot(reviews: Int) = WidgetSnapshot(1, 0, 0, reviews, 20, emptyList(), 0L)

    private val updates = MutableSharedFlow<WidgetSnapshot>()
    private var collections = 0
    private val published = ArrayList<WidgetSnapshot>()

    private fun source(): Flow<WidgetSnapshot> {
        collections++
        return updates
    }

    @Test
    fun nothingIsComputedWithoutAWidget() =
        runTest(UnconfinedTestDispatcher()) {
            val driver = WidgetDriver(backgroundScope, ::source) { published += it }
            driver.sync(hasWidgets = false)
            assertEquals(0, collections)
            assertFalse(driver.running)
        }

    @Test
    fun oneCollectorPublishesEverySnapshot() =
        runTest(UnconfinedTestDispatcher()) {
            val driver = WidgetDriver(backgroundScope, ::source) { published += it }
            driver.sync(hasWidgets = true)
            driver.sync(hasWidgets = true)
            assertEquals(1, collections)
            updates.emit(snapshot(1))
            updates.emit(snapshot(2))
            assertEquals(listOf(snapshot(1), snapshot(2)), published)
            assertEquals(snapshot(2), driver.latest.value)
        }

    @Test
    fun theLastWidgetGoingAwayStopsIt() =
        runTest(UnconfinedTestDispatcher()) {
            val driver = WidgetDriver(backgroundScope, ::source) { published += it }
            driver.sync(hasWidgets = true)
            updates.emit(snapshot(1))
            driver.sync(hasWidgets = false)
            assertFalse(driver.running)
            assertNull(driver.latest.value)
            updates.emit(snapshot(2))
            assertEquals(listOf(snapshot(1)), published)
        }

    @Test
    fun aFailingSnapshotDoesNotCrashAndTheNextSyncRestarts() =
        runTest(UnconfinedTestDispatcher()) {
            var fail = true
            val driver =
                WidgetDriver(backgroundScope, {
                    collections++
                    if (fail) flow { throw IllegalStateException("database closed") } else updates
                }) { published += it }
            driver.sync(hasWidgets = true)
            assertFalse(driver.running)
            fail = false
            driver.sync(hasWidgets = true)
            assertTrue(driver.running)
            updates.emit(snapshot(3))
            assertEquals(listOf(snapshot(3)), published)
            assertEquals(2, collections)
        }

    @Test
    fun aFailingUpdateKeepsCollecting() =
        runTest(UnconfinedTestDispatcher()) {
            val driver =
                WidgetDriver(backgroundScope, ::source) {
                    if (it.reviewsToday == 1) error("widget host gone")
                    published += it
                }
            driver.sync(hasWidgets = true)
            updates.emit(snapshot(1))
            updates.emit(snapshot(2))
            assertTrue(driver.running)
            assertEquals(listOf(snapshot(2)), published)
            assertEquals(snapshot(2), driver.latest.value)
        }
}
