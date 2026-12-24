package com.breckneck.debtbook.overview

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.SouthWest
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.ui.components.AnimatedAmount
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.rememberAnimatedProgress
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.moneyLabel
import com.breckneck.debtbook.goal.main.model.GoalUi
import com.breckneck.debtbook.goal.main.screen.GoalListProgress
import com.breckneck.debtbook.goal.ui.GoalCoverPhoto
import com.breckneck.deptbook.domain.util.MoneyDisplay
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
private fun accent(late: Boolean) = with(bubbleColors()) { if (late) overdue else dueSoon }

@Composable
internal fun deadlineBackground(late: Boolean) = with(bubbleColors()) {
    if (late) overdueContainer else dueSoonContainer
}

@Composable
internal fun <T> DeadlineCard(
    section: Section,
    items: List<T>,
    today: String,
    expanded: Boolean,
    toggle: (Boolean) -> Unit,
    day: (T) -> String,
    navigate: (OverviewTarget) -> Unit,
    rowKey: (T) -> Int,
    visible: List<T> = if (expanded) items else items.take(3),
    rowModifier: ((T) -> Modifier)? = null,
    row: @Composable (T) -> Unit,
) {
    val debts = section == Section.DEBTS
    val placement = if (debts) Placement.URGENT_DEBTS else Placement.URGENT_GOALS
    val more = items.size - 3
    val scope = rememberCoroutineScope()
    val anchor = remember { BringIntoViewRequester() }
    BubbleGroup {
        Column(Modifier.padding(horizontal = 9.dp).padding(top = 2.dp, bottom = 9.dp)) {
            SectionHeader(section, navigate, Modifier.padding(horizontal = 4.dp), Placement.URGENT_HEADER,
                enabled = items.isNotEmpty())
            val resize = if (rowModifier == null) tween<IntSize>(240) else snap()
            Column(Modifier.animateContentSize(resize), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (entries in visible.groupBy { day(it) < today }.values) {
                    Column(Modifier.clip(RoundedCornerShape(12.dp))) {
                        entries.forEachIndexed { i, entry ->
                            key(rowKey(entry)) {
                                val target = entry === items.getOrNull(3)
                                val modifier = rowModifier?.invoke(entry) ?: Modifier
                                Column(if (target) modifier.bringIntoViewRequester(anchor) else modifier) {
                                    if (i > 0) HorizontalDivider(Modifier.padding(start = 58.dp, end = 10.dp), thickness = 0.5.dp, color = bubbleColors().border)
                                    row(entry)
                                }
                            }
                        }
                    }
                }
            }
            if (more > 0) {
                val late = !expanded && day(items[3]) < today
                val shape = RoundedCornerShape(12.dp)
                val color = if (late) accent(true) else bubbleColors().onMint
                val rotation by animateFloatAsState(if (expanded) 180f else 0f, tween(240))
                val description = stringResource(if (expanded) R.string.overview_expanded else R.string.overview_collapsed)
                val action = if (expanded) Action.COLLAPSE else Action.EXPAND
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
                    .background(if (late) deadlineBackground(true) else bubbleColors().background)
                    .semantics { stateDescription = description }
                    .action(action, placement) {
                        toggle(!expanded)
                        if (!expanded) scope.launch {
                            withFrameNanos { }
                            withFrameNanos { }
                            anchor.bringIntoView()
                        }
                    }.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (expanded) stringResource(R.string.overview_collapse) else pluralStringResource(
                        if (debts) R.plurals.overview_more_debts else R.plurals.overview_more_goals, more, more),
                        Modifier.weight(1f, false), color, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.rotate(rotation), tint = color)
                }
            }
        }
    }
}

@Composable
internal fun LoanRow(loan: DatedLoan, today: String, navigate: (OverviewTarget) -> Unit, enabled: Boolean = true) {
    val direction = stringResource(if (loan.payable) R.string.overview_repay else R.string.overview_collect)
    val caption = if (loan.purpose.isNullOrBlank()) direction else "$direction · \u2068${loan.purpose}\u2069"
    DeadlineRow(loan.day, today, loan.name, caption, null, Modifier.action(
        Action.OPEN_LOAN, Placement.URGENT_DEBTS, enabled,
    ) { navigate(OverviewTarget.Loan(loan)) }, payable = loan.payable, amount = {
        AnimatedAmount(loan.amount, loan.amount.moneyLabel(loan.currency),
            style = MaterialTheme.typography.titleMedium.copy(color = bubbleColors().ink, fontWeight = FontWeight.SemiBold))
    })
}

@Composable
internal fun GoalRow(goal: GoalUi, today: String, navigate: (OverviewTarget) -> Unit) {
    val day = requireNotNull(goal.deadline)
    val caption = goal.photoPath?.let { displayDay(day, "dMMM") }
    DeadlineRow(day, today, goal.name, caption,
        goal.photoPath, Modifier.action(Action.OPEN_GOAL, Placement.URGENT_GOALS) { navigate(OverviewTarget.Details(goal.goalId)) },
        amount = {
            RemainingAmount(goal)
        },
        progress = { GoalProgress(goal) },
    )
}

@Composable
private fun RemainingAmount(goal: GoalUi) {
    val amount = goal.remainingAmount
    val caption = stringResource(R.string.overview_remaining, amount)
    val style = LocalTextStyle.current.copy(fontWeight = FontWeight.SemiBold, color = bubbleColors().ink)
    BoxWithConstraints {
        val width = rememberTextMeasurer().measure(amount, style = style, softWrap = false).size.width
        if (width <= constraints.maxWidth) {
            Text(caption, style = style, textAlign = TextAlign.End)
        } else {
            // Keep the amount intact even at large font scales or with a very long balance.
            Column(horizontalAlignment = Alignment.End) {
                val before = caption.substringBefore(amount).trim()
                val after = caption.substringAfter(amount).trim()
                if (before.isNotEmpty()) Text(before, style = style)
                AnimatedAmount(goal.totalValue - goal.savedValue, MoneyDisplay.Label(amount), style = style, singleLine = true)
                if (after.isNotEmpty()) Text(after, style = style)
            }
        }
    }
}

@Composable
private fun DeadlineRow(
    day: String,
    today: String,
    name: String,
    caption: String?,
    photo: String?,
    modifier: Modifier,
    amount: @Composable () -> Unit,
    payable: Boolean? = null,
    progress: (@Composable () -> Unit)? = null,
) {
    val days = remember(today, day) { daysUntil(today, day) }
    val color = accent(days < 0)
    val status = when {
        days < 0 -> pluralStringResource(R.plurals.overview_late, abs(days), abs(days))
        days == 0 -> stringResource(R.string.finance_today)
        days == 1 -> stringResource(R.string.overview_tomorrow)
        else -> pluralStringResource(R.plurals.overview_soon, days, days)
    }
    Column(modifier.fillMaxWidth().padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            var failed by remember(photo) { mutableStateOf(false) }
            val thumbnail = Modifier.width(42.dp).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
            if (photo != null && !failed) {
                AsyncImage(photo, regionalDate(day), thumbnail.height(44.dp), contentScale = ContentScale.Crop, onError = { failed = true })
            } else {
                Column(thumbnail.background(deadlineBackground(days < 0)), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Text(day.takeLast(2).toInt().toString(), color = color, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 20.sp)
                    Text(displayDay(day, "MMM").trimEnd('.').take(4), color = color, fontSize = 12.sp, lineHeight = 14.sp)
                    if (day.take(4) != today.take(4)) Text(day.take(4), color = color, fontSize = 11.sp, lineHeight = 13.sp)
                }
            }
            val details: @Composable () -> Unit = {
                Text(name, fontWeight = FontWeight.SemiBold, color = bubbleColors().ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (caption != null) Row {
                    if (payable != null) Icon(if (payable) Icons.Outlined.NorthEast else Icons.Outlined.SouthWest,
                        null, Modifier.size(16.dp), tint = bubbleColors().muted)
                    Text(caption, color = bubbleColors().muted, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 3,
                        fontWeight = FontWeight.Medium, overflow = TextOverflow.Ellipsis)
                }
            }
            val balance: @Composable () -> Unit = {
                amount()
                Text(status, color = color, fontSize = 13.sp, lineHeight = 16.sp, textAlign = TextAlign.End)
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                if (maxWidth < with(LocalDensity.current) { 196.sp.toDp() }) {
                    Column {
                        details()
                        Spacer(Modifier.height(3.dp))
                        balance()
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Column(Modifier.weight(1f)) { details() }
                        Column(Modifier.weight(.83f), horizontalAlignment = Alignment.End) { balance() }
                    }
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = bubbleColors().muted)
        }
        progress?.invoke()
    }
}

@Composable
private fun GoalProgress(goal: GoalUi) {
    Spacer(Modifier.height(4.dp))
    GoalListProgress(goal, rememberAnimatedProgress(goal.progress))
    AnimatedAmount(goal.savedValue, MoneyDisplay.Label(stringResource(R.string.overview_saved, goal.savedAmount, goal.totalAmount)),
        style = MaterialTheme.typography.bodyMedium.copy(color = bubbleColors().muted))
}

@Composable
internal fun GoalCard(goal: GoalUi, navigate: (OverviewTarget) -> Unit) {
    BubbleGroup {
        SectionHeader(Section.GOALS, navigate, Modifier.padding(horizontal = 16.dp))
        Column(Modifier.fillMaxWidth().action(Action.OPEN_GOAL, Placement.GOAL_CARD) {
            navigate(OverviewTarget.Details(goal.goalId))
        }.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            goal.photoPath?.let { GoalCoverPhoto(it); Spacer(Modifier.height(10.dp)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(goal.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
            Text(goal.deadline?.let { regionalDate(it) } ?: stringResource(R.string.debt_no_due), color = bubbleColors().muted)
            GoalProgress(goal)
            Text(if (goal.isReached) stringResource(R.string.goal_reached) else
                stringResource(R.string.overview_remaining, goal.remainingAmount), fontWeight = FontWeight.SemiBold)
        }
    }
}
