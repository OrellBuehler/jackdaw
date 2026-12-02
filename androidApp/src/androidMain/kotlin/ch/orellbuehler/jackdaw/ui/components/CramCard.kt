package ch.orellbuehler.jackdaw.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.orellbuehler.jackdaw.R
import ch.orellbuehler.jackdaw.store.CramStatus
import ch.orellbuehler.jackdaw.ui.theme.cardSurface
import ch.orellbuehler.jackdaw.ui.theme.jackdaw
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

private enum class CramConfirm {
    None,
    Restart,
    End,
}

fun cramDaysAway(
    examDate: String,
    today: LocalDate,
): Int? = runCatching { ChronoUnit.DAYS.between(today, LocalDate.parse(examDate)).toInt() }.getOrNull()

fun cramToGo(status: CramStatus): Int? = status.quotaToday?.let { maxOf(0, it - status.doneToday) }

fun cramDateToIso(utcMillis: Long): String =
    Instant
        .ofEpochMilli(utcMillis)
        .atZone(ZoneOffset.UTC)
        .toLocalDate()
        .toString()

private fun cramDateToMillis(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

@Composable
fun CramCard(
    status: CramStatus?,
    onStart: () -> Unit,
    onAgain: () -> Unit,
    onExamDate: (String?) -> Unit,
    onRestart: () -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (status == null || status.total == 0) return
    var menu by remember { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(CramConfirm.None) }
    val complete = status.active && status.done >= status.total

    if (!status.active) {
        Card(
            onClick = onStart,
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        ) {
            Row(
                Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(Icons.Rounded.Style, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.cram_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        stringResource(R.string.cram_caption),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Icon(Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        return
    }

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.cardSurface)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(if (complete) R.string.cram_complete else R.string.cram_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    stringResource(R.string.cram_progress, status.done, status.total),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Rounded.MoreVert, stringResource(R.string.action_more))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (status.examDate == null) R.string.cram_exam_set else R.string.cram_exam_change)) },
                        leadingIcon = { Icon(Icons.Rounded.Event, null) },
                        onClick = {
                            menu = false
                            picking = true
                        },
                    )
                    if (status.examDate != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.cram_exam_clear)) },
                            leadingIcon = { Icon(Icons.Rounded.EventBusy, null) },
                            onClick = {
                                menu = false
                                onExamDate(null)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.cram_restart)) },
                        leadingIcon = { Icon(Icons.Rounded.RestartAlt, null) },
                        onClick = {
                            menu = false
                            confirm = CramConfirm.Restart
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.cram_end)) },
                        leadingIcon = { Icon(Icons.Rounded.Stop, null) },
                        onClick = {
                            menu = false
                            confirm = CramConfirm.End
                        },
                    )
                }
            }
        }
        SlimProgressBar(
            status.done.toFloat() / status.total,
            trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
            color = if (complete) MaterialTheme.jackdaw.success else MaterialTheme.colorScheme.primary,
            height = 8.dp,
        )
        ExamLine(status, complete)
        if (complete) {
            OutlinedButton(onClick = onAgain, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Icon(Icons.Rounded.CheckCircle, null, Modifier.size(20.dp), tint = MaterialTheme.jackdaw.success)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.cram_again), maxLines = 1)
            }
        } else {
            Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.cram_next_round), maxLines = 1)
            }
        }
    }

    if (picking) {
        ExamDatePicker(
            examDate = status.examDate,
            onPick = {
                picking = false
                onExamDate(it)
            },
            onDismiss = { picking = false },
        )
    }
    when (confirm) {
        CramConfirm.None -> Unit
        CramConfirm.Restart ->
            AlertDialog(
                onDismissRequest = { confirm = CramConfirm.None },
                title = { Text(stringResource(R.string.cram_restart_title)) },
                text = { Text(stringResource(R.string.cram_restart_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirm = CramConfirm.None
                        onRestart()
                    }) { Text(stringResource(R.string.cram_restart)) }
                },
                dismissButton = { TextButton(onClick = { confirm = CramConfirm.None }) { Text(stringResource(R.string.action_cancel)) } },
            )
        CramConfirm.End ->
            AlertDialog(
                onDismissRequest = { confirm = CramConfirm.None },
                title = { Text(stringResource(R.string.cram_end_title)) },
                text = { Text(stringResource(R.string.cram_end_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirm = CramConfirm.None
                        onEnd()
                    }) { Text(stringResource(R.string.cram_end_confirm), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { confirm = CramConfirm.None }) { Text(stringResource(R.string.action_cancel)) } },
            )
    }
}

@Composable
private fun ExamLine(
    status: CramStatus,
    complete: Boolean,
) {
    val examDate = status.examDate ?: return
    val away = cramDaysAway(examDate, LocalDate.now()) ?: return
    val exam =
        when {
            away < 0 -> stringResource(R.string.cram_exam_passed)
            away == 0 -> stringResource(R.string.cram_exam_today)
            away == 1 -> stringResource(R.string.cram_exam_tomorrow)
            else -> stringResource(R.string.cram_exam_days, away)
        }
    val toGo = cramToGo(status)
    val quota =
        when {
            complete || toGo == null -> null
            toGo == 0 -> stringResource(R.string.cram_quota_reached)
            else -> stringResource(R.string.cram_to_go_today, toGo)
        }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Rounded.Event, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            listOfNotNull(exam, quota).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExamDatePicker(
    examDate: String?,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val today = remember { LocalDate.now() }
    val todayMillis = remember { cramDateToMillis(today) }
    val selectable =
        remember {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis >= todayMillis

                override fun isSelectableYear(year: Int): Boolean = year >= today.year
            }
        }
    val state =
        rememberDatePickerState(
            initialSelectedDateMillis =
                examDate?.let { runCatching { cramDateToMillis(LocalDate.parse(it)) }.getOrNull() }?.takeIf { it >= todayMillis },
            selectableDates = selectable,
        )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onPick(cramDateToIso(it)) } },
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) {
        DatePicker(
            state,
            title = {
                Text(
                    stringResource(R.string.cram_exam_dialog_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp),
                )
            },
        )
    }
}
