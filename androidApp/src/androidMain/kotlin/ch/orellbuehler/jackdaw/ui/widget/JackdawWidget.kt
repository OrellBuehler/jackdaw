package ch.orellbuehler.jackdaw.ui.widget

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProviders
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import ch.orellbuehler.jackdaw.JackdawApplication
import ch.orellbuehler.jackdaw.MainActivity
import ch.orellbuehler.jackdaw.R
import ch.orellbuehler.jackdaw.ui.theme.DarkColors
import ch.orellbuehler.jackdaw.ui.theme.LightColors
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import androidx.glance.material3.ColorProviders as materialColors

class JackdawWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(WidgetLayout.sizes)

    override val stateDefinition: GlanceStateDefinition<*>? = null

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        val sdk = (context.applicationContext as JackdawApplication).sdk
        coroutineScope {
            val snapshots = sdk.observeWidgetSnapshot().stateIn(this)
            launch { snapshots.collect { WidgetRefresh.schedule(context, it) } }
            provideContent {
                val snapshot by snapshots.collectAsState()
                GlanceTheme(colors = widgetColors()) {
                    WidgetContent(WidgetUi.of(snapshot))
                }
            }
        }
    }
}

private val brandColors: ColorProviders = materialColors(light = LightColors, dark = DarkColors)

@Composable
private fun widgetColors(): ColorProviders = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) GlanceTheme.colors else brandColors

@Composable
private fun WidgetContent(ui: WidgetUi) {
    val layout = WidgetLayout.of(LocalSize.current)
    val centered = layout == WidgetLayout.COMPACT || ui is WidgetUi.NoPacks
    Box(
        modifier =
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(GlanceTheme.colors.widgetBackground)
                .cornerRadius(20.dp)
                .padding(if (layout == WidgetLayout.COMPACT) 8.dp else 14.dp)
                .clickable(actionStartActivity<MainActivity>()),
        contentAlignment = if (centered) Alignment.Center else Alignment.TopStart,
    ) {
        when (ui) {
            WidgetUi.NoPacks -> NoPacks(layout)
            is WidgetUi.Progress ->
                when (layout) {
                    WidgetLayout.COMPACT -> Compact(ui)
                    WidgetLayout.SMALL -> Small(ui)
                    WidgetLayout.BAR -> Bar(ui)
                    WidgetLayout.WIDE -> Wide(ui)
                }
        }
    }
}

@Composable
private fun NoPacks(layout: WidgetLayout) {
    val context = LocalContext.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
        Icon(R.drawable.ic_widget_packs, 28.dp)
        Text(
            context.getString(R.string.empty_title),
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            maxLines = 2,
        )
        if (layout == WidgetLayout.SMALL || layout == WidgetLayout.WIDE) {
            Text(
                context.getString(R.string.library_add_pack),
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Compact(ui: WidgetUi.Progress) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
        Due(ui, 28.sp, 28.dp)
        Text(dueLabel(ui), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
    }
}

@Composable
private fun Small(ui: WidgetUi.Progress) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Streak(ui.streak, compact = true)
        Spacer(GlanceModifier.defaultWeight())
        Due(ui, 40.sp, 36.dp)
        Text(dueLabel(ui), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp), maxLines = 1)
        Spacer(GlanceModifier.defaultWeight())
        Goal(ui, detailed = false)
    }
}

@Composable
private fun Bar(ui: WidgetUi.Progress) {
    val context = LocalContext.current
    Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Due(ui, 28.sp, 28.dp)
        Spacer(GlanceModifier.width(8.dp))
        Text(dueLabel(ui), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp), maxLines = 1)
        Spacer(GlanceModifier.defaultWeight())
        Streak(ui.streak, compact = true)
        Spacer(GlanceModifier.width(12.dp))
        Text(
            context.getString(R.string.stats_today_value, ui.reviewsToday, ui.dailyGoal),
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
    }
}

@Composable
private fun Wide(ui: WidgetUi.Progress) {
    val context = LocalContext.current
    Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Due(ui, 44.sp, 40.dp)
            Text(
                if (ui.caughtUp) {
                    context.getString(R.string.library_all_caught_up)
                } else {
                    context.resources.getQuantityString(R.plurals.widget_reviews_due, ui.dueCount)
                },
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
                maxLines = 2,
            )
        }
        Spacer(GlanceModifier.width(12.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Streak(ui.streak, compact = false)
            Spacer(GlanceModifier.height(10.dp))
            Goal(ui, detailed = true)
        }
    }
}

@Composable
private fun Due(
    ui: WidgetUi.Progress,
    textSize: TextUnit,
    iconSize: Dp,
) {
    if (ui.caughtUp) {
        Icon(R.drawable.ic_widget_done, iconSize)
    } else {
        Text(
            ui.dueText,
            style = TextStyle(color = GlanceTheme.colors.primary, fontSize = textSize, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}

@Composable
private fun dueLabel(ui: WidgetUi.Progress): String =
    LocalContext.current.getString(if (ui.caughtUp) R.string.library_all_caught_up else R.string.widget_due)

@Composable
private fun Streak(
    streak: Int,
    compact: Boolean,
) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_streak),
            contentDescription = context.getString(R.string.stats_streak),
            modifier = GlanceModifier.size(16.dp),
            colorFilter = ColorFilter.tint(GlanceTheme.colors.tertiary),
        )
        Spacer(GlanceModifier.width(4.dp))
        Text(
            if (compact) streak.toString() else context.resources.getQuantityString(R.plurals.streak_days, streak, streak),
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
    }
}

@Composable
private fun Goal(
    ui: WidgetUi.Progress,
    detailed: Boolean,
) {
    val context = LocalContext.current
    val text =
        when {
            ui.goalReached -> context.getString(R.string.today_goal_reached)
            detailed -> context.getString(R.string.today_reviews, ui.reviewsToday, ui.dailyGoal)
            else -> context.getString(R.string.stats_today_value, ui.reviewsToday, ui.dailyGoal)
        }
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        LinearProgressIndicator(
            progress = ui.goalProgress,
            modifier = GlanceModifier.fillMaxWidth().height(6.dp),
            color = GlanceTheme.colors.primary,
            backgroundColor = GlanceTheme.colors.secondaryContainer,
        )
        Spacer(GlanceModifier.height(4.dp))
        Text(text, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
    }
}

@Composable
private fun Icon(
    resId: Int,
    size: Dp,
) {
    Image(
        provider = ImageProvider(resId),
        contentDescription = null,
        modifier = GlanceModifier.size(size),
        colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
    )
}
