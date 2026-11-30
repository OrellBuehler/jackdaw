package ch.orellbuehler.jackdaw.store

import ch.orellbuehler.jackdaw.db.JackdawDatabase
import ch.orellbuehler.jackdaw.study.LearningState
import ch.orellbuehler.jackdaw.study.Schedule
import ch.orellbuehler.jackdaw.study.Scheduler
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus

internal class WidgetStore(
    private val db: JackdawDatabase,
    private val env: Env,
    private val packs: PackStore,
    private val settings: SettingsStore,
) {
    fun snapshot(): WidgetSnapshot {
        val now = env.now()
        val zone = env.timeZone()
        val today = env.today(now)
        val dayStarts = (1..FORECAST_DAYS + 1).map { today.plus(it, DateTimeUnit.DAY).atStartOfDayIn(zone).toEpochMilliseconds() }
        val until = dayStarts.last()
        val reviews =
            db.reviewQueries
                .logByDay()
                .executeAsList()
                .associate { it.day.toInt() to it.reviews.toInt() }
        val cutoffs = env.cutoffs(now)
        val dueNow = packs.dueTotals(cutoffs).third
        val upcoming =
            db.reviewQueries
                .upcomingDue(cutoffs.learnUntil, until + Scheduler.LEARN_AHEAD_MS, cutoffs.reviewUntil, until)
                .executeAsList()
                .map { Schedule(LearningState.fromCode(it.state.toInt()), 0, 0, it.due_at, 0, 0, 0L) }

        fun at(time: Long): WidgetForecast {
            val due = env.cutoffs(time)
            val day = env.epochDay(time)
            return WidgetForecast(time, dueNow + upcoming.count { due.isDue(it) }, currentStreak(reviews.keys, day), reviews[day] ?: 0)
        }

        val learningDue = upcoming.filter { it.state == LearningState.LEARNING }.map { it.dueAt - Scheduler.LEARN_AHEAD_MS }
        val changes = (dayStarts.dropLast(1) + learningDue).filter { it > now && it < until }.distinct().sorted()
        val current = at(now)
        val forecast = ArrayList<WidgetForecast>()
        var last = current
        for (time in changes) {
            val next = at(time)
            if (next.dueCount != last.dueCount || next.streak != last.streak || next.reviewsToday != last.reviewsToday) {
                forecast += next
                last = next
            }
        }
        val packCount = db.packQueries.countActivePacks().executeAsOne()
        return WidgetSnapshot(
            packCount = packCount.toInt(),
            dueCount = current.dueCount,
            streak = current.streak,
            reviewsToday = current.reviewsToday,
            dailyGoal = settings.get().dailyGoal,
            forecast = forecast,
            forecastUntil = until,
        )
    }

    companion object {
        const val FORECAST_DAYS = 2
    }
}
