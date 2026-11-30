package ch.orellbuehler.jackdaw.ui.widget

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import ch.orellbuehler.jackdaw.store.WidgetForecast
import ch.orellbuehler.jackdaw.store.WidgetSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WidgetModelTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L

    private fun snapshot(
        packCount: Int = 1,
        dueCount: Int = 0,
        streak: Int = 0,
        reviewsToday: Int = 0,
        dailyGoal: Int = 20,
        forecast: List<WidgetForecast> = emptyList(),
        forecastUntil: Long = now + 48 * hour,
    ) = WidgetSnapshot(packCount, dueCount, streak, reviewsToday, dailyGoal, forecast, forecastUntil)

    @Test
    fun anEmptyLibraryAsksForAPack() {
        assertEquals(WidgetUi.NoPacks, WidgetUi.of(snapshot(packCount = 0)))
    }

    @Test
    fun aLibraryOfArchivedPacksIsCaughtUpNotEmpty() {
        assertEquals(WidgetUi.Progress(0, 4, 0, 20), WidgetUi.of(snapshot(packCount = 3, streak = 4)))
    }

    @Test
    fun progressCarriesTheSnapshotNumbers() {
        val ui = assertIs<WidgetUi.Progress>(WidgetUi.of(snapshot(dueCount = 4, streak = 3, reviewsToday = 5)))
        assertEquals(WidgetUi.Progress(dueCount = 4, streak = 3, reviewsToday = 5, dailyGoal = 20), ui)
        assertFalse(ui.caughtUp)
        assertEquals("4", ui.dueText)
    }

    @Test
    fun nothingDueIsCaughtUp() {
        val ui = assertIs<WidgetUi.Progress>(WidgetUi.of(snapshot(streak = 2)))
        assertTrue(ui.caughtUp)
    }

    @Test
    fun goalProgressIsClampedAndReachedAtTheGoal() {
        assertEquals(0f, WidgetUi.Progress(0, 0, 0, 20).goalProgress)
        assertEquals(0.4f, WidgetUi.Progress(0, 0, 8, 20).goalProgress)
        assertEquals(1f, WidgetUi.Progress(0, 0, 45, 20).goalProgress)
        assertFalse(WidgetUi.Progress(0, 0, 19, 20).goalReached)
        assertTrue(WidgetUi.Progress(0, 0, 20, 20).goalReached)
    }

    @Test
    fun hugeCountsAreCapped() {
        assertEquals("999", WidgetUi.Progress(999, 0, 0, 20).dueText)
        assertEquals("999+", WidgetUi.Progress(12_345, 0, 0, 20).dueText)
        assertEquals("999+", WidgetUi.Progress(0, 1_000, 0, 20).streakText)
    }

    @Test
    fun layoutIsTheClosestBreakpointThatFitsLikeTheLauncherPicksIt() {
        assertEquals(WidgetLayout.COMPACT, WidgetLayout.of(DpSize(130.dp, 102.dp)), "2x1")
        assertEquals(WidgetLayout.COMPACT, WidgetLayout.of(DpSize(130.dp, 51.dp)), "2x1 landscape")
        assertEquals(WidgetLayout.SMALL, WidgetLayout.of(DpSize(130.dp, 220.dp)), "2x2")
        assertEquals(WidgetLayout.BAR, WidgetLayout.of(DpSize(203.dp, 102.dp)), "3x1")
        assertEquals(WidgetLayout.BAR, WidgetLayout.of(DpSize(276.dp, 102.dp)), "4x1")
        assertEquals(WidgetLayout.SMALL, WidgetLayout.of(DpSize(203.dp, 220.dp)), "3x2")
        assertEquals(WidgetLayout.WIDE, WidgetLayout.of(DpSize(276.dp, 220.dp)), "4x2")
        assertEquals(WidgetLayout.COMPACT, WidgetLayout.of(DpSize(57.dp, 40.dp)), "smaller than every breakpoint")
        WidgetLayout.entries.forEach { assertEquals(it, WidgetLayout.of(it.size)) }
    }

    @Test
    fun refreshesAtTheNextChange() {
        val forecast =
            listOf(
                WidgetForecast(now - hour, 1, 1, 0),
                WidgetForecast(now + 3 * hour, 2, 1, 0),
                WidgetForecast(now + 27 * hour, 2, 0, 0),
            )
        assertEquals(now + 3 * hour, nextRefreshAt(snapshot(forecast = forecast), now))
        assertEquals(now + 27 * hour, nextRefreshAt(snapshot(forecast = forecast), now + 3 * hour))
    }

    @Test
    fun refreshesAtTheEndOfTheForecastWhenNothingChanges() {
        assertEquals(now + 48 * hour, nextRefreshAt(snapshot(), now))
    }

    @Test
    fun aStaleSnapshotDoesNotRefreshInALoop() {
        assertEquals(now + MIN_REFRESH_DELAY_MS, nextRefreshAt(snapshot(forecastUntil = now - hour), now))
    }
}
