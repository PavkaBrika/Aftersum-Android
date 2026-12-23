package com.breckneck.debtbook.finance.comparison

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntryScreen
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.ui.components.BubbleFilterChip
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleSectionTitle
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.FinanceDatePicker
import com.breckneck.debtbook.finance.main.IntervalOption
import com.breckneck.debtbook.finance.main.IntervalOptions
import com.breckneck.debtbook.finance.main.PeriodField
import com.breckneck.debtbook.finance.main.PeriodSheet
import com.breckneck.debtbook.finance.rememberFinanceTracking
import com.breckneck.debtbook.overview.daysUntil
import com.breckneck.debtbook.overview.shiftDays
import com.breckneck.deptbook.domain.util.FinanceInterval

private enum class DateField(val label: Int, val action: EntryAction) {
    FIRST_START(R.string.finance_range_start, EntryAction.COMPARISON_FIRST_START),
    FIRST_END(R.string.finance_range_end, EntryAction.COMPARISON_FIRST_END),
    SECOND_START(R.string.finance_range_start, EntryAction.COMPARISON_SECOND_START),
    SECOND_END(R.string.finance_range_end, EntryAction.COMPARISON_SECOND_END),
    PAYDAY(R.string.comparison_payday, EntryAction.COMPARISON_PAYDAY),
}

@Composable
internal fun ComparisonPeriodSheet(
    choice: ComparisonChoice,
    today: String,
    active: Boolean,
    analytics: EntryAnalytics,
    onApply: (ComparisonChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    val initial = remember(choice, today) { choice.ranges(today) }
    var first by rememberSaveable { mutableStateOf(initial.first.start) }
    var firstEnd by rememberSaveable { mutableStateOf(initial.first.endInclusive) }
    var second by rememberSaveable { mutableStateOf(initial.second.start) }
    var secondEnd by rememberSaveable { mutableStateOf(initial.second.endInclusive) }
    var aroundPayday by rememberSaveable { mutableStateOf(initial.payday) }
    var payday by rememberSaveable { mutableStateOf(if (initial.payday) second else today.shiftDays(-9)) }
    var length by rememberSaveable { mutableIntStateOf(if (initial.payday) daysUntil(second, secondEnd) + 1 else 10) }
    var editing by rememberSaveable { mutableStateOf<DateField?>(null) }
    val tracking = rememberFinanceTracking(analytics, EntryScreen.COMPARISON_PERIOD, active && editing == null)
    val feedback = LocalHapticFeedback.current
    val draft = if (aroundPayday) {
        ComparisonChoice.aroundPayday(payday, length)
    } else ComparisonChoice(FinanceInterval.DATE_RANGE, second, secondEnd, first, firstEnd)
    val error = when {
        !aroundPayday && (first > firstEnd || second > secondEnd) -> R.string.finance_range_invalid
        !aroundPayday && first == second && firstEnd == secondEnd -> R.string.comparison_identical
        else -> null
    }

    fun value(field: DateField) = when (field) {
        DateField.FIRST_START -> first
        DateField.FIRST_END -> firstEnd
        DateField.SECOND_START -> second
        DateField.SECOND_END -> secondEnd
        DateField.PAYDAY -> payday
    }

    @Composable
    fun dateField(field: DateField, enabled: Boolean) {
        PeriodField(
            field.label, regionalDate(value(field)), enabled,
            tracking.visible(field.action, enabled).testTag("comparison-${field.name}"),
        ) {
            if (editing == null) {
                tracking.pressed(field.action)
                editing = field
            }
        }
    }

    @Composable
    fun range(label: Int, start: DateField, end: DateField, enabled: Boolean) {
        BubbleSectionTitle(stringResource(label))
        BubbleGroup {
            dateField(start, enabled)
            HorizontalDivider(color = bubbleColors().border)
            dateField(end, enabled)
        }
    }

    PeriodSheet(
        onDismiss = { tracking.pressed(EntryAction.CLOSE_COMPARISON_PERIOD); onDismiss() },
        valid = error == null,
        applyModifier = { tracking.visible(EntryAction.APPLY_COMPARISON, it) },
        apply = {
            tracking.pressed(EntryAction.APPLY_COMPARISON)
            if (draft.ranges(today) == initial.copy(shortened = false)) onDismiss() else onApply(draft)
        },
    ) { enabled ->
        IntervalOptions(listOf(listOf(false, true))) { usePayday, modifier ->
            val action = if (usePayday) EntryAction.COMPARE_PAYDAY else EntryAction.COMPARE_RANGES
            val label = if (usePayday) R.string.comparison_around_payday else R.string.comparison_two_periods
            IntervalOption(label, aroundPayday == usePayday, enabled, modifier.then(tracking.visible(action, enabled))) {
                tracking.pressed(action)
                if (aroundPayday != usePayday) feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                aroundPayday = usePayday
            }
        }
        AnimatedContent(aroundPayday, label = "Comparison date fields") { pay ->
            val canSelect = enabled && pay == aroundPayday
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (pay) {
                    BubbleGroup { dateField(DateField.PAYDAY, canSelect) }
                    Text(stringResource(R.string.comparison_duration))
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (count in listOf(7, 10, 14, 30)) {
                            BubbleFilterChip(
                                count.toString(), count == length, enabled = canSelect,
                                modifier = tracking.visible(EntryAction.COMPARISON_LENGTH, canSelect),
                                onClick = {
                                    tracking.pressed(EntryAction.COMPARISON_LENGTH)
                                    if (length != count) feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    length = count
                                },
                            )
                        }
                    }
                    Explanation(R.string.comparison_payday_hint)
                    if (aroundPayday) {
                        Text(stringResource(R.string.comparison_date_pair, regionalDate(requireNotNull(draft.firstDay)),
                            regionalDate(requireNotNull(draft.firstEnd)), regionalDate(draft.day), regionalDate(draft.endDay)))
                    }
                } else {
                    range(R.string.comparison_first, DateField.FIRST_START, DateField.FIRST_END, canSelect)
                    range(R.string.comparison_second, DateField.SECOND_START, DateField.SECOND_END, canSelect)
                    if (error != null) {
                        Text(stringResource(error), color = bubbleColors().danger, style = MaterialTheme.typography.bodyMedium)
                    } else if (!aroundPayday) {
                        val ranges = draft.ranges(today)
                        if (ranges.overlap) Explanation(R.string.comparison_overlap)
                        if (ranges.unequal) Explanation(R.string.comparison_unequal)
                    }
                }
            }
        }
    }
    editing?.let { field ->
        val calendar = rememberFinanceTracking(analytics, EntryScreen.COMPARISON_DATE, active)
        FinanceDatePicker(
            day = value(field).coerceIn("1900-01-01", "2100-12-31"),
            confirmModifier = { calendar.visible(EntryAction.APPLY_COMPARISON_DATE, it) },
            onSelect = { day ->
                calendar.pressed(EntryAction.APPLY_COMPARISON_DATE)
                when (field) {
                    DateField.FIRST_START -> first = day
                    DateField.FIRST_END -> firstEnd = day
                    DateField.SECOND_START -> second = day
                    DateField.SECOND_END -> secondEnd = day
                    DateField.PAYDAY -> payday = day
                }
                editing = null
            },
            onDismiss = { calendar.pressed(EntryAction.CANCEL_COMPARISON_DATE); editing = null },
        )
    }
}
