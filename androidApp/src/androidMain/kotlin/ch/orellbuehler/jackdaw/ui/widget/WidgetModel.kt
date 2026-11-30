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
        val dueText: String get() = if (dueCount > MAX_SHOWN) "$MAX_SHOWN+" else dueCount.toString()
    }

    companion object {
        const val MAX_SHOWN = 999

        fun of(snapshot: WidgetSnapshot): WidgetUi =
            if (snapshot.packCount == 0) {
                NoPacks
            } else {
                Progress(snapshot.dueCount, snapshot.streak, snapshot.reviewsToday, snapshot.dailyGoal)
            }
    }
}

enum class WidgetLayout {
    COMPACT,
    SMALL,
    BAR,
    WIDE,
    ;

    companion object {
        private val compact = DpSize(48.dp, 48.dp)
        private val small = DpSize(110.dp, 110.dp)
        private val bar = DpSize(200.dp, 48.dp)
        private val wide = DpSize(200.dp, 110.dp)

        val sizes: Set<DpSize> = setOf(compact, small, bar, wide)

        fun of(size: DpSize): WidgetLayout =
            when {
                size.width >= wide.width && size.height >= wide.height -> WIDE
                size.width >= bar.width -> BAR
                size.width >= small.width && size.height >= small.height -> SMALL
                else -> COMPACT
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
