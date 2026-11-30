package ch.orellbuehler.jackdaw.store

import app.cash.turbine.test
import ch.orellbuehler.jackdaw.FakeClock
import ch.orellbuehler.jackdaw.JackdawSdk
import ch.orellbuehler.jackdaw.study.Grade
import ch.orellbuehler.jackdaw.study.SessionConfig
import ch.orellbuehler.jackdaw.study.SessionState
import ch.orellbuehler.jackdaw.sync.newTestDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val HOUR = 3_600_000L
private const val MINUTE = 60_000L
private val ZURICH = TimeZone.of("Europe/Zurich")

private fun flipPack(
    id: String,
    cards: Int,
): String {
    val items = (1..cards).joinToString(",") { """{"id":"c$it","type":"card","front":"front $it","back":"back $it"}""" }
    return """{"format":"jackdaw-pack","version":1,"id":"$id","title":"$id",
        "study":{"exercises":{"card":["flip"]},"reversible":false,"newPerSession":50},"items":[$items]}"""
}

private class Widgets(
    var zone: TimeZone,
    start: LocalDateTime,
) {
    val clock = FakeClock(start.toInstant(zone).toEpochMilliseconds())
    val sdk = JackdawSdk(newTestDriver(), clock, { zone }, Random(3), Dispatchers.Unconfined)

    fun local(
        month: Int,
        day: Int,
        hour: Int = 0,
        minute: Int = 0,
    ): Long = LocalDateTime(2026, month, day, hour, minute).toInstant(zone).toEpochMilliseconds()

    fun moveTo(
        month: Int,
        day: Int,
        hour: Int = 0,
        minute: Int = 0,
    ) {
        clock.millis = local(month, day, hour, minute)
    }

    suspend fun import(
        id: String,
        cards: Int,
    ) {
        assertIs<ImportResult.Success>(sdk.importPack(flipPack(id, cards)))
    }

    suspend fun study(
        packId: String,
        grade: Grade = Grade.GOOD,
        config: SessionConfig = SessionConfig.learn(),
    ) {
        val session = sdk.startSession(packId, config)
        var retry = false
        while (true) {
            when (val state = session.state.value) {
                is SessionState.Question -> {
                    retry = state.isRetry
                    session.reveal()
                }
                is SessionState.Feedback -> session.selfGrade(if (retry) Grade.GOOD else grade)
                is SessionState.Finished -> return
            }
        }
    }

    suspend fun snapshot(): WidgetSnapshot = sdk.widgetSnapshot()

    suspend fun stats(): Stats = sdk.observeStats().first()

    suspend fun assertAgreesWithStats(snapshot: WidgetSnapshot) {
        val stats = stats()
        assertEquals(stats.dueToday, snapshot.dueCount, "due")
        assertEquals(stats.currentStreak, snapshot.streak, "streak")
        assertEquals(stats.reviewsToday, snapshot.reviewsToday, "reviews today")
        assertEquals(stats.dailyGoal, snapshot.dailyGoal, "goal")
    }

    suspend fun assertForecastHolds(snapshot: WidgetSnapshot) {
        val start = clock.millis
        val moments = (start until snapshot.forecastUntil step HOUR) + snapshot.forecast.flatMap { listOf(it.at - 1, it.at) }
        for (time in moments.sorted()) {
            clock.millis = time
            val expected = snapshot.forecast.lastOrNull { it.at <= time }
            val stats = stats()
            assertEquals(expected?.dueCount ?: snapshot.dueCount, stats.dueToday, "due at $time")
            assertEquals(expected?.streak ?: snapshot.streak, stats.currentStreak, "streak at $time")
            assertEquals(expected?.reviewsToday ?: snapshot.reviewsToday, stats.reviewsToday, "reviews at $time")
        }
        clock.millis = start
    }
}

class WidgetSnapshotTest {
    @Test
    fun anEmptyLibraryHasNothingToForecast() =
        runTest {
            val widgets = Widgets(TimeZone.UTC, LocalDateTime(2026, 11, 20, 12, 0))
            assertEquals(
                WidgetSnapshot(
                    packCount = 0,
                    dueCount = 0,
                    streak = 0,
                    reviewsToday = 0,
                    dailyGoal = SettingsStore.DEFAULT_DAILY_GOAL,
                    forecast = emptyList(),
                    forecastUntil = widgets.local(11, 23),
                ),
                widgets.snapshot(),
            )
        }

    @Test
    fun reviewsBecomeDueAtMidnightAndTheDayRollsOver() =
        runTest {
            val widgets = Widgets(TimeZone.UTC, LocalDateTime(2026, 11, 20, 12, 0))
            widgets.import("a", cards = 3)
            widgets.study("a")
            val snapshot = widgets.snapshot()
            assertEquals(1, snapshot.packCount)
            assertEquals(0, snapshot.dueCount)
            assertEquals(1, snapshot.streak)
            assertEquals(3, snapshot.reviewsToday)
            assertEquals(
                listOf(
                    WidgetForecast(widgets.local(11, 21), dueCount = 3, streak = 1, reviewsToday = 0),
                    WidgetForecast(widgets.local(11, 22), dueCount = 3, streak = 0, reviewsToday = 0),
                ),
                snapshot.forecast,
            )
            assertEquals(widgets.local(11, 23), snapshot.forecastUntil)
            widgets.assertAgreesWithStats(snapshot)
            widgets.assertForecastHolds(snapshot)
        }

    @Test
    fun theForecastIsWhatTheAppShowsWhenTheTimeComes() =
        runTest {
            val widgets = Widgets(ZURICH, LocalDateTime(2026, 11, 17, 20, 0))
            widgets.import("a", cards = 4)
            widgets.import("b", cards = 3)
            widgets.import("c", cards = 2)
            widgets.import("d", cards = 2)
            widgets.study("a")
            widgets.moveTo(11, 18, 20, 30)
            widgets.study("b", Grade.EASY)
            widgets.moveTo(11, 20, 9, 0)
            widgets.study("c")
            widgets.study("a", config = SessionConfig.practice().withSize(1))
            widgets.study("d", Grade.AGAIN)
            widgets.moveTo(11, 20, 22, 0)
            val snapshot = widgets.snapshot()
            assertEquals(4, snapshot.packCount)
            assertEquals(6, snapshot.dueCount, "a is overdue, d is learning")
            assertEquals(1, snapshot.streak, "nothing was studied on the 19th")
            assertEquals(5, snapshot.reviewsToday)
            assertEquals(
                listOf(
                    WidgetForecast(widgets.local(11, 21), dueCount = 8, streak = 1, reviewsToday = 0),
                    WidgetForecast(widgets.local(11, 22), dueCount = 11, streak = 0, reviewsToday = 0),
                ),
                snapshot.forecast,
            )
            widgets.assertAgreesWithStats(snapshot)
            widgets.assertForecastHolds(snapshot)
        }

    @Test
    fun dayBoundariesFollowTheDeviceTimeZone() =
        runTest {
            val zurich = Widgets(ZURICH, LocalDateTime(2026, 11, 20, 23, 30))
            zurich.import("a", cards = 2)
            zurich.study("a")
            val inZurich = zurich.snapshot()
            assertEquals(LocalDateTime(2026, 11, 20, 23, 0).toInstant(TimeZone.UTC).toEpochMilliseconds(), inZurich.forecast.first().at)
            assertEquals(LocalDateTime(2026, 11, 22, 23, 0).toInstant(TimeZone.UTC).toEpochMilliseconds(), inZurich.forecastUntil)
            zurich.assertForecastHolds(inZurich)

            val utc = Widgets(TimeZone.UTC, LocalDateTime(2026, 11, 20, 22, 30))
            utc.import("a", cards = 2)
            utc.study("a")
            val inUtc = utc.snapshot()
            assertEquals(utc.clock.millis, zurich.clock.millis)
            assertEquals(LocalDateTime(2026, 11, 21, 0, 0).toInstant(TimeZone.UTC).toEpochMilliseconds(), inUtc.forecast.first().at)
            utc.assertForecastHolds(inUtc)
        }

    @Test
    fun aDaylightSavingDayIsShorter() =
        runTest {
            val widgets = Widgets(ZURICH, LocalDateTime(2026, 3, 28, 12, 0))
            widgets.import("a", cards = 2)
            widgets.study("a")
            val snapshot = widgets.snapshot()
            assertEquals(
                listOf(
                    WidgetForecast(widgets.local(3, 29), dueCount = 2, streak = 1, reviewsToday = 0),
                    WidgetForecast(widgets.local(3, 30), dueCount = 2, streak = 0, reviewsToday = 0),
                ),
                snapshot.forecast,
            )
            assertEquals(23 * HOUR, snapshot.forecast[1].at - snapshot.forecast[0].at)
            assertEquals(LocalDateTime(2026, 3, 30, 22, 0).toInstant(TimeZone.UTC).toEpochMilliseconds(), snapshot.forecastUntil)
            widgets.assertForecastHolds(snapshot)
        }

    @Test
    fun aNewTimeZoneMovesTheDayBoundaries() =
        runTest {
            val widgets = Widgets(TimeZone.UTC, LocalDateTime(2026, 11, 20, 12, 0))
            widgets.import("a", cards = 2)
            widgets.study("a")
            widgets.sdk.observeWidgetSnapshot().test {
                val before = awaitItem()
                assertEquals(widgets.local(11, 21), before.forecast.first().at)
                widgets.zone = TimeZone.of("America/New_York")
                widgets.sdk.refresh()
                val after = awaitItem()
                assertEquals(widgets.local(11, 21), after.forecast.first().at)
                assertEquals(before.forecast.first().at + 5 * HOUR, after.forecast.first().at)
                widgets.assertForecastHolds(after)
            }
        }

    @Test
    fun archivedPacksAreLeftOutLikeInTheApp() =
        runTest {
            val widgets = Widgets(TimeZone.UTC, LocalDateTime(2026, 11, 20, 12, 0))
            widgets.import("a", cards = 2)
            widgets.import("b", cards = 3)
            widgets.study("a")
            widgets.study("b")
            widgets.sdk.setPackArchived("b", true)
            val snapshot = widgets.snapshot()
            assertEquals(2, snapshot.packCount, "archived packs are still installed")
            assertEquals(2, snapshot.forecast.first().dueCount)
            assertEquals(5, snapshot.reviewsToday, "archiving keeps the activity")
            widgets.assertForecastHolds(snapshot)
            widgets.sdk.setPackArchived("b", false)
            assertEquals(
                5,
                widgets
                    .snapshot()
                    .forecast
                    .first()
                    .dueCount,
            )
        }

    @Test
    fun aLibraryWithOnlyArchivedPacksIsNotEmpty() =
        runTest {
            val widgets = Widgets(TimeZone.UTC, LocalDateTime(2026, 11, 20, 12, 0))
            widgets.import("a", cards = 2)
            widgets.study("a")
            widgets.sdk.setPackArchived("a", true)
            val snapshot = widgets.snapshot()
            assertEquals(1, snapshot.packCount)
            assertEquals(0, snapshot.dueCount)
            assertEquals(
                listOf(
                    WidgetForecast(widgets.local(11, 21), dueCount = 0, streak = 1, reviewsToday = 0),
                    WidgetForecast(widgets.local(11, 22), dueCount = 0, streak = 0, reviewsToday = 0),
                ),
                snapshot.forecast,
            )
            widgets.assertAgreesWithStats(snapshot)
            widgets.assertForecastHolds(snapshot)
        }

    @Test
    fun aLearningCardRecordedAheadOfTheClockBecomesDueLater() =
        runTest {
            val widgets = Widgets(TimeZone.UTC, LocalDateTime(2026, 11, 20, 12, 0))
            widgets.import("a", cards = 2)
            widgets.study("a", Grade.AGAIN)
            widgets.moveTo(11, 20, 11, 0)
            val snapshot = widgets.snapshot()
            assertEquals(0, snapshot.dueCount)
            assertEquals(
                listOf(
                    WidgetForecast(widgets.local(11, 20, 11, 50), dueCount = 2, streak = 1, reviewsToday = 2),
                    WidgetForecast(widgets.local(11, 21), dueCount = 2, streak = 1, reviewsToday = 0),
                    WidgetForecast(widgets.local(11, 22), dueCount = 2, streak = 0, reviewsToday = 0),
                ),
                snapshot.forecast,
            )
            widgets.assertForecastHolds(snapshot)
            widgets.moveTo(11, 20, 11, 50)
            assertEquals(snapshot.forecast.drop(1), widgets.snapshot().forecast)
        }

    @Test
    fun itEmitsOnlyWhenTheNumbersChange() =
        runTest {
            val widgets = Widgets(TimeZone.UTC, LocalDateTime(2026, 11, 20, 12, 0))
            widgets.import("a", cards = 3)
            widgets.sdk.observeWidgetSnapshot().test {
                assertEquals(0, awaitItem().reviewsToday)
                widgets.sdk.setTheme(ThemePreference.DARK)
                widgets.sdk.refresh()
                expectNoEvents()
                widgets.sdk.setDailyGoal(5)
                assertEquals(5, awaitItem().dailyGoal)
                widgets.study("a", config = SessionConfig.practice().withSize(1))
                assertEquals(1, awaitItem().reviewsToday)
                widgets.clock.advanceMinutes(10 * 60)
                widgets.sdk.refresh()
                expectNoEvents()
                widgets.clock.advanceMinutes(4 * 60)
                widgets.sdk.refresh()
                val tomorrow = awaitItem()
                assertEquals(0, tomorrow.reviewsToday)
                assertEquals(1, tomorrow.streak)
                assertEquals(widgets.local(11, 24), tomorrow.forecastUntil)
                cancelAndIgnoreRemainingEvents()
            }
            widgets.sdk.deletePack("a")
            val empty = widgets.snapshot()
            assertEquals(0, empty.packCount)
            assertTrue(empty.forecast.isNotEmpty(), "the streak still ends tomorrow")
        }
}
