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
import androidx.glance.material3.ColorProviders as materialColors

class JackdawWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(WidgetLayout.sizes)

    override val stateDefinition: GlanceStateDefinition<*>? = null

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        val app = context.applicationContext as JackdawApplication
        app.widgets.sync(hasWidgets = true)
        val latest = app.widgets.latest
        val initial = latest.value ?: app.sdk.widgetSnapshot().also { WidgetRefresh.schedule(context, it) }
        provideContent {
            val snapshot by latest.collectAsState()
            GlanceTheme(colors = widgetColors()) {
                WidgetContent(WidgetUi.of(snapshot ?: initial))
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
    val short = layout == WidgetLayout.COMPACT || layout == WidgetLayout.BAR
    Box(
        modifier =
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(GlanceTheme.colors.widgetBackground)
                .cornerRadius(20.dp)
                .padding(horizontal = if (short) 10.dp else 12.dp, vertical = if (short) 6.dp else 12.dp)
                .clickable(actionStartActivity<MainActivity>()),
        contentAlignment = if (ui is WidgetUi.NoPacks || short) Alignment.Center else Alignment.TopStart,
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
    when (layout) {
        WidgetLayout.COMPACT ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                Icon(R.drawable.ic_widget_packs, 18.dp)
                Text(context.getString(R.string.widget_no_packs), style = strong(12.sp), maxLines = 1)
            }
        WidgetLayout.BAR ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(R.drawable.ic_widget_packs, 18.dp)
                Spacer(GlanceModifier.width(6.dp))
                Text(context.getString(R.string.empty_title), style = strong(12.sp), maxLines = 1)
            }
        WidgetLayout.SMALL, WidgetLayout.WIDE ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                Icon(R.drawable.ic_widget_packs, 24.dp)
                Spacer(GlanceModifier.height(4.dp))
                Text(context.getString(R.string.empty_title), style = strong(12.sp), maxLines = 2)
                Text(context.getString(R.string.library_add_pack), style = quiet(12.sp), maxLines = 1)
            }
    }
}

@Composable
private fun Compact(ui: WidgetUi.Progress) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Due(ui, 22.sp, 20.dp)
        Spacer(GlanceModifier.width(4.dp))
        Text(
            context.getString(if (ui.caughtUp) R.string.widget_done else R.string.widget_due),
            style = quiet(12.sp),
            maxLines = 1,
        )
    }
}

@Composable
private fun Bar(ui: WidgetUi.Progress) {
    val context = LocalContext.current
    Column(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Due(ui, 22.sp, 20.dp)
            Spacer(GlanceModifier.width(if (ui.caughtUp) 6.dp else 4.dp))
            Text(
                context.getString(if (ui.caughtUp) R.string.library_all_caught_up else R.string.widget_due),
                style = quiet(12.sp),
                maxLines = 1,
            )
            Spacer(GlanceModifier.defaultWeight())
            Streak(ui, long = false)
        }
        Spacer(GlanceModifier.height(4.dp))
        GoalBar(ui)
    }
}

@Composable
private fun Small(ui: WidgetUi.Progress) {
    val context = LocalContext.current
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Due(ui, 32.sp, 30.dp)
        Text(
            context.getString(if (ui.caughtUp) R.string.library_all_caught_up else R.string.widget_due),
            style = quiet(12.sp),
            maxLines = 1,
        )
        Spacer(GlanceModifier.defaultWeight())
        GoalBar(ui)
        Spacer(GlanceModifier.height(4.dp))
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                context.getString(R.string.widget_goal_short, ui.reviewsToday, ui.dailyGoal),
                style = quiet(12.sp),
                maxLines = 1,
            )
            Spacer(GlanceModifier.defaultWeight())
            Streak(ui, long = false)
        }
    }
}

@Composable
private fun Wide(ui: WidgetUi.Progress) {
    val context = LocalContext.current
    Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Due(ui, 40.sp, 36.dp)
            Text(
                if (ui.caughtUp) {
                    context.getString(R.string.library_all_caught_up)
                } else {
                    context.resources.getQuantityString(R.plurals.widget_reviews_due, ui.dueCount)
                },
                style = quiet(12.sp),
                maxLines = 2,
            )
        }
        Spacer(GlanceModifier.width(16.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Streak(ui, long = true)
            Spacer(GlanceModifier.height(10.dp))
            GoalBar(ui)
            Spacer(GlanceModifier.height(4.dp))
            Text(
                if (ui.goalReached) {
                    context.getString(R.string.today_goal_reached)
                } else {
                    context.getString(R.string.widget_goal_today, ui.reviewsToday, ui.dailyGoal)
                },
                style = quiet(12.sp),
                maxLines = 2,
            )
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
private fun Streak(
    ui: WidgetUi.Progress,
    long: Boolean,
) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_streak),
            contentDescription = context.getString(R.string.stats_streak),
            modifier = GlanceModifier.size(14.dp),
            colorFilter = ColorFilter.tint(GlanceTheme.colors.tertiary),
        )
        Spacer(GlanceModifier.width(3.dp))
        Text(
            if (long) context.resources.getQuantityString(R.plurals.widget_streak, ui.streak, ui.streak) else ui.streakText,
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
    }
}

@Composable
private fun GoalBar(ui: WidgetUi.Progress) {
    LinearProgressIndicator(
        progress = ui.goalProgress,
        modifier = GlanceModifier.fillMaxWidth().height(4.dp),
        color = GlanceTheme.colors.primary,
        backgroundColor = GlanceTheme.colors.secondaryContainer,
    )
}

@Composable
private fun strong(size: TextUnit) = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = size, fontWeight = FontWeight.Bold)

@Composable
private fun quiet(size: TextUnit) = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = size)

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
