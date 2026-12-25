package com.breckneck.debtbook.finance.main

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.components.BubbleBottomSheet
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleFieldRow
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.debtbook.core.ui.components.LocalFullHeightSheet
import com.breckneck.debtbook.core.ui.components.inlineEnter
import com.breckneck.debtbook.core.ui.components.inlineExit
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.FinanceDatePicker
import com.breckneck.debtbook.settings.SettingsChoiceRow
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Formatter
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

private enum class DateField { ANCHOR, START, END }

@Composable
internal fun FinancePeriodSheet(period: FinancePeriod, onApply: (FinancePeriod) -> Unit, onDismiss: () -> Unit) {
    val colors = bubbleColors()
    val locale = regionalDateLocale()
    val feedback = LocalHapticFeedback.current
    var interval by rememberSaveable { mutableStateOf(period.interval) }
    var day by rememberSaveable { mutableStateOf(period.day) }
    var rangeStart by rememberSaveable { mutableStateOf(period.days().start) }
    var rangeEnd by rememberSaveable { mutableStateOf(period.days().endInclusive) }
    var dateField by rememberSaveable { mutableStateOf<DateField?>(null) }
    var choosingWeek by rememberSaveable { mutableStateOf(false) }
    val draft = if (interval == FinanceInterval.DATE_RANGE) {
        if (rangeStart <= rangeEnd) FinancePeriod(interval, rangeStart, rangeEnd) else null
    } else {
        FinancePeriod(interval, day)
    }

    PeriodSheet(onDismiss, valid = draft != null, apply = { draft?.let(onApply) }) { active ->
        val range = FinanceInterval.DATE_RANGE
        IntervalOptions(FinanceInterval.entries.filter { it != range }.chunked(2) + listOf(listOf(range))) { option, modifier ->
            IntervalOption(option.labelResource, option == interval, active, modifier) {
                if (option == range && interval != range) feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                interval = option
            }
        }
        val label = when (interval) {
            FinanceInterval.DAY -> R.string.finance_period_day
            FinanceInterval.WEEK -> R.string.finance_choose_week
            FinanceInterval.MONTH -> R.string.finance_period_month_day
            FinanceInterval.YEAR -> R.string.finance_period_year_day
            FinanceInterval.DATE_RANGE -> R.string.finance_range_start
        }
        val value = when (interval) {
            FinanceInterval.WEEK -> requireNotNull(draft).label(locale)
            FinanceInterval.DATE_RANGE -> LedgerDate.display(rangeStart, locale)
            else -> LedgerDate.display(day, locale)
        }
        val note = when {
            draft == null -> stringResource(R.string.finance_range_invalid) to colors.danger
            interval == FinanceInterval.MONTH || interval == FinanceInterval.YEAR ->
                stringResource(R.string.finance_period_preview, draft.label(locale)) to colors.muted
            else -> null
        }
        Column {
            PeriodDates(
                label, value, LedgerDate.display(rangeEnd, locale), interval == range, active,
                onFirst = {
                    when (interval) {
                        FinanceInterval.WEEK -> choosingWeek = true
                        FinanceInterval.DATE_RANGE -> dateField = DateField.START
                        else -> dateField = DateField.ANCHOR
                    }
                },
                onEnd = { dateField = DateField.END },
            )
            AnimatedContent(
                targetState = note,
                contentKey = { it != null },
                transitionSpec = {
                    // Match the expansion and collapse of the end date row.
                    val duration = if (targetState == null) 240 else 180
                    (fadeIn(tween(150)) togetherWith fadeOut(tween(150)))
                        .using(SizeTransform { _, _ -> tween(duration) })
                },
                label = "Period note",
            ) { displayedNote ->
                if (displayedNote != null) {
                    Text(
                        displayedNote.first,
                        Modifier.padding(top = 12.dp).then(
                            if (note == null) Modifier.clearAndSetSemantics {} else Modifier,
                        ),
                        color = displayedNote.second,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
    dateField?.let { field ->
        val selectedDay = when (field) {
            DateField.ANCHOR -> day
            DateField.START -> rangeStart
            DateField.END -> rangeEnd
        }
        FinanceDatePicker(selectedDay, onSelect = { selected ->
            when (field) {
                DateField.ANCHOR -> day = selected
                DateField.START -> rangeStart = selected
                DateField.END -> rangeEnd = selected
            }
            dateField = null
        }, onDismiss = { dateField = null })
    }
    if (choosingWeek) {
        WeekPicker(day, onSelect = { weekStart ->
            val currentWeek = FinancePeriod(FinanceInterval.WEEK, day).days()
            if (weekStart != currentWeek.start) day = weekStart
            choosingWeek = false
        }, onDismiss = { choosingWeek = false })
    }
}

@Composable
internal fun PeriodSheet(
    onDismiss: () -> Unit,
    valid: Boolean,
    apply: () -> Unit,
    onClose: () -> Unit = {},
    applyModifier: @Composable (Boolean) -> Modifier = { Modifier },
    content: @Composable (Boolean) -> Unit,
) {
    BubbleBottomSheet(onDismiss) { active, close ->
        BubbleSheetHeader(stringResource(R.string.finance_period), { onClose(); close() },
            enabled = active, floating = LocalFullHeightSheet.current)
        content(active)
        val enabled = active && valid
        BubbleButton(apply, applyModifier(enabled).fillMaxWidth(), enabled = enabled) {
            Text(stringResource(R.string.finance_apply_period))
        }
    }
}

@Composable
internal fun <T> IntervalOptions(rows: List<List<T>>, option: @Composable (T, Modifier) -> Unit) {
    Column(
        Modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEach { options ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { option(it, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
internal fun IntervalOption(
    label: Int,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = bubbleColors()
    val shape = RoundedCornerShape(16.dp)
    val container by animateColorAsState(if (selected) colors.mint else colors.paper, tween(180), label = "Interval fill")
    val outline by animateColorAsState(
        if (selected) colors.onMint.copy(alpha = .48f) else colors.border,
        tween(180),
        label = "Interval outline",
    )
    val checkAlpha by animateFloatAsState(if (selected) 1f else 0f, tween(180), label = "Interval check")
    val ink = if (selected) colors.onMint else colors.ink
    Row(
        modifier.clip(shape)
            .background(container)
            .border(1.dp, outline, shape)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (label == R.string.finance_date_range) {
            Icon(Icons.Outlined.DateRange, null, Modifier.size(18.dp), tint = ink)
        }
        Text(stringResource(label), Modifier.weight(1f), color = ink, style = MaterialTheme.typography.titleSmall)
        Icon(Icons.Filled.Check, null, Modifier.size(18.dp).alpha(checkAlpha), tint = colors.onMint)
    }
}

@Composable
private fun PeriodDates(
    label: Int,
    value: String,
    end: String,
    range: Boolean,
    enabled: Boolean,
    onFirst: () -> Unit,
    onEnd: () -> Unit,
) {
    val colors = bubbleColors()
    val accent by animateFloatAsState(if (range) 1f else 0f, tween(220), label = "Calendar accent")
    var groupHeight by remember { mutableIntStateOf(0) }
    var firstHeight by remember { mutableIntStateOf(0) }
    var endHeight by remember { mutableIntStateOf(0) }
    val divider = 1.dp
    BubbleGroup(Modifier.onSizeChanged { groupHeight = it.height }) {
        PeriodField(
            label, value, enabled,
            Modifier.onSizeChanged { firstHeight = it.height }.zIndex(1f),
            leading = {
                PeriodCalendar(accent, Modifier.drawBehind {
                    // Follow the measured expansion, including reversals and wrapped dates.
                    val visible = groupHeight - firstHeight
                    if (visible > 0 && endHeight > 0) {
                        val progress = (visible.toFloat() / (endHeight + divider.roundToPx())).coerceAtMost(1f)
                        val gap = (firstHeight + endHeight) / 2f + divider.roundToPx() - size.height
                        val start = Offset(center.x, size.height)
                        drawLine(
                            color = colors.onMint.copy(alpha = .65f * progress),
                            start = start,
                            end = start.copy(y = start.y + gap * progress),
                            strokeWidth = 4.dp.toPx(),
                            cap = StrokeCap.Butt,
                        )
                    }
                })
            },
            onClick = onFirst,
        )
        AnimatedVisibility(visible = range, enter = inlineEnter(), exit = inlineExit) {
            Column(if (range) Modifier else Modifier.clearAndSetSemantics {}) {
                HorizontalDivider(thickness = divider, color = colors.border)
                PeriodField(
                    R.string.finance_range_end, end, enabled && range,
                    Modifier.onSizeChanged { endHeight = it.height },
                    leading = { PeriodCalendar(1f) },
                    onClick = onEnd,
                )
            }
        }
    }
}

@Composable
private fun PeriodCalendar(progress: Float, modifier: Modifier = Modifier) {
    val colors = bubbleColors()
    Box(
        modifier.fillMaxSize().background(lerp(colors.background, colors.mint, progress), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.DateRange, null, Modifier.size(18.dp), tint = lerp(colors.muted, colors.onMint, progress))
    }
}

@Composable
internal fun PeriodField(
    label: Int,
    value: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    BubbleFieldRow(
        Icons.Outlined.DateRange,
        stringResource(label),
        modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        leading = leading,
    ) { Text(value) }
}

@Composable
private fun WeekPicker(day: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val colors = bubbleColors()
    val context = LocalContext.current
    val locale = regionalDateLocale()
    var monthDay by rememberSaveable { mutableStateOf(FinancePeriod(FinanceInterval.MONTH, day).days().start) }
    var choosingMonth by rememberSaveable { mutableStateOf(false) }
    val month = FinancePeriod(FinanceInterval.MONTH, monthDay)
    val weeks = remember(monthDay) {
        val monthEnd = month.days().endInclusive
        generateSequence(FinancePeriod(FinanceInterval.WEEK, monthDay)) { it.shifted(1) }
            .map { it.days() }
            .takeWhile { it.start <= monthEnd }
            .toList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 12.dp),
        containerColor = colors.paper,
        titleContentColor = colors.ink,
        textContentColor = colors.ink,
        title = { Text(stringResource(R.string.finance_choose_week)) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ monthDay = month.shifted(-1).day }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.finance_previous_month))
                    }
                    TextButton({ choosingMonth = true }, Modifier.weight(1f)) {
                        Text(month.label(locale), textAlign = TextAlign.Center)
                    }
                    IconButton({ monthDay = month.shifted(1).day }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.finance_next_month))
                    }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).selectableGroup()) {
                    weeks.forEach { week ->
                        SettingsChoiceRow(week.weekPickerLabel(context, locale), selected = day in week) { onSelect(week.start) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (choosingMonth) {
        FinanceDatePicker(monthDay, onSelect = {
            monthDay = FinancePeriod(FinanceInterval.MONTH, it).days().start
            choosingMonth = false
        }, onDismiss = { choosingMonth = false })
    }
}

internal val FinanceInterval.labelResource: Int
    get() = when (this) {
        FinanceInterval.DAY -> R.string.day
        FinanceInterval.WEEK -> R.string.week
        FinanceInterval.MONTH -> R.string.month
        FinanceInterval.YEAR -> R.string.year_full
        FinanceInterval.DATE_RANGE -> R.string.finance_date_range
    }

internal fun FinancePeriod.label(locale: Locale): String = when (interval) {
    FinanceInterval.DAY -> LedgerDate.display(day, locale)
    FinanceInterval.WEEK, FinanceInterval.DATE_RANGE -> days().dateLabel(locale)
    FinanceInterval.MONTH, FinanceInterval.YEAR -> {
        val skeleton = if (interval == FinanceInterval.MONTH) "yMMMM" else "y"
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(LedgerDate.pickerMillis(day)))
    }
}

private fun ClosedRange<String>.dateLabel(locale: Locale): String =
    if (start == endInclusive) LedgerDate.display(start, locale)
    else "${LedgerDate.display(start, locale)} – ${LedgerDate.display(endInclusive, locale)}"

internal fun ClosedRange<String>.weekPickerLabel(context: Context, locale: Locale = context.regionalDateLocale()): String =
    Formatter(locale).use { formatter ->
        DateUtils.formatDateRange(
            context,
            formatter,
            LedgerDate.pickerMillis(start),
            // An interval ending at midnight can display the preceding day.
            LedgerDate.pickerMillis(endInclusive) + TimeUnit.HOURS.toMillis(12),
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_UTC,
        ).toString()
    }
