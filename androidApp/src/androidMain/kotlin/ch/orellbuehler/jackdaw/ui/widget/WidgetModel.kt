package ch.orellbuehler.jackdaw.ui.widget

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import ch.orellbuehler.jackdaw.store.WidgetSnapshot

sealed interface WidgetUi {
    data object NoPacks : WidgetUi

    data class Progress(
        val dueCount: Int,
        val streak: Int,
        val reviewsToday: Int,
        val dailyGoal: Int,
    ) : WidgetUi {
        val caughtUp: Boolean get() = dueCount == 0
        val goalReached: Boolean get() = reviewsToday >= dailyGoal
        val goalProgress: Float get() = if (dailyGoal <= 0) 1f else (reviewsToday.toFloat() / dailyGoal).coerceIn(0f, 1f)
        val dueText: String get() = capped(dueCount)
        val streakText: String get() = capped(streak)
    }

    companion object {
        const val MAX_SHOWN = 999

        fun of(snapshot: WidgetSnapshot): WidgetUi =
            if (snapshot.packCount == 0) {
                NoPacks
            } else {
                Progress(snapshot.dueCount, snapshot.streak, snapshot.reviewsToday, snapshot.dailyGoal)
            }

        fun capped(value: Int): String = if (value > MAX_SHOWN) "$MAX_SHOWN+" else value.toString()
    }
}

enum class WidgetLayout(
    val size: DpSize,
) {
    COMPACT(DpSize(110.dp, 48.dp)),
    SMALL(DpSize(130.dp, 110.dp)),
    BAR(DpSize(200.dp, 48.dp)),
    WIDE(DpSize(270.dp, 110.dp)),
    ;

    companion object {
        val sizes: Set<DpSize> = entries.map { it.size }.toSet()

        fun of(size: DpSize): WidgetLayout =
            entries
                .filter { it.size.width <= size.width && it.size.height <= size.height }
                .minByOrNull { distance(it.size, size) }
                ?: COMPACT

        private fun distance(
            a: DpSize,
            b: DpSize,
        ): Float {
            val dx = (a.width - b.width).value
            val dy = (a.height - b.height).value
            return dx * dx + dy * dy
        }
    }
}

fun nextRefreshAt(
    snapshot: WidgetSnapshot,
    now: Long,
): Long {
    val next = snapshot.forecast.firstOrNull { it.at > now }?.at ?: snapshot.forecastUntil
    return maxOf(next, now + MIN_REFRESH_DELAY_MS)
}

const val MIN_REFRESH_DELAY_MS = 60_000L
