package com.breckneck.debtbook.overview

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.components.AnimatedAmount
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.theme.LocalDebtBookDarkTheme
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.goal.main.model.GoalUi
import com.breckneck.debtbook.goal.ui.GoalCoverPhoto
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
private fun accent(late: Boolean) = if (LocalDebtBookDarkTheme.current) {
    if (late) Color(0xFFFFAAA9) else Color(0xFFFFCB73)
} else if (late) Color(0xFFAF2A33) else Color(0xFF8D4906)

@Composable
internal fun deadlineBackground(late: Boolean) = if (LocalDebtBookDarkTheme.current) {
    if (late) Color(0xFF452629) else Color(0xFF40311D)
} else if (late) Color(0xFFFFE3E2) else Color(0xFFFFEDC7)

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
                for ((late, entries) in visible.groupBy { day(it) < today }) {
                    Column(Modifier.clip(RoundedCornerShape(16.dp)).background(deadlineBackground(late))) {
                        entries.forEachIndexed { i, entry ->
                            key(rowKey(entry)) {
                                val target = entry === items.getOrNull(3)
                                val modifier = rowModifier?.invoke(entry) ?: Modifier
                                Column(if (target) modifier.bringIntoViewRequester(anchor) else modifier) {
                                    if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = accent(late).copy(.2f))
                                    row(entry)
                                }
                            }
                        }
                    }
                }
            }
            if (more > 0) {
                val late = !expanded && day(items[3]) < today
                val shape = RoundedCornerShape(16.dp)
                val color = if (late) accent(true) else bubbleColors().onMint
                val rotation by animateFloatAsState(if (expanded) 180f else 0f, tween(240))
                val description = stringResource(if (expanded) R.string.overview_expanded else R.string.overview_collapsed)
                val action = if (expanded) Action.COLLAPSE else Action.EXPAND
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
                    .background(if (late) deadlineBackground(true) else bubbleColors().mint)
                    .then(if (late) Modifier.border(1.dp, color, shape) else Modifier)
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
internal fun LoanRow(loan: DatedLoan, today: String, navigate: (OverviewTarget) -> Unit, sheet: Boolean = false, enabled: Boolean = true) {
    val direction = stringResource(if (loan.payable) R.string.overview_repay else R.string.overview_collect)
    val caption = if (loan.purpose.isNullOrBlank()) direction else "$direction · \u2068${loan.purpose}\u2069"
    DeadlineRow(loan.day, today, loan.name, caption, null, Modifier.action(
        Action.OPEN_LOAN, if (sheet) null else Placement.URGENT_DEBTS, enabled,
    ) { navigate(OverviewTarget.Loan(loan)) }, payable = loan.payable, amount = {
        AnimatedAmount(loan.amount, loan.amount.financeMoney(loan.currency),
            style = MaterialTheme.typography.titleMedium.copy(color = bubbleColors().ink, fontWeight = FontWeight.SemiBold))
    })
}

@Composable
internal fun GoalRow(goal: GoalUi, today: String, navigate: (OverviewTarget) -> Unit) {
    val day = requireNotNull(goal.deadline)
    val percent = (goal.progress * 100).roundToInt().coerceAtMost(99)
    val caption = if (goal.photoPath == null) stringResource(R.string.overview_progress, percent)
        else "${displayDay(day, "dMMM")} · ${java.text.NumberFormat.getPercentInstance(regionalDateLocale()).format(percent / 100.0)}"
    DeadlineRow(day, today, goal.name, caption,
        goal.photoPath, Modifier.action(Action.OPEN_GOAL, Placement.URGENT_GOALS) { navigate(OverviewTarget.Details(goal.goalId)) },
        amount = {
            Text(stringResource(R.string.overview_remaining, goal.remainingAmount), color = bubbleColors().ink,
                textAlign = TextAlign.End, fontWeight = FontWeight.SemiBold)
        },
        progress = { GoalProgress(goal, if (LocalDebtBookDarkTheme.current) accent(day < today)
            else if (day < today) Color(0xFFDA4046) else Color(0xFFCE7111)) },
    )
}

@Composable
private fun DeadlineRow(
    day: String,
    today: String,
    name: String,
    caption: String,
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
                Column(thumbnail.background(bubbleColors().paper), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Text(day.takeLast(2).toInt().toString(), color = color, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 20.sp)
                    Text(displayDay(day, "MMM").trimEnd('.').take(4), color = color, fontSize = 12.sp, lineHeight = 14.sp)
                    if (day.take(4) != today.take(4)) Text(day.take(4), color = color, fontSize = 11.sp, lineHeight = 13.sp)
                }
            }
            val details: @Composable () -> Unit = {
                Text(name, fontWeight = FontWeight.SemiBold, color = bubbleColors().ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row {
                    if (payable != null) Icon(if (payable) Icons.Outlined.NorthEast else Icons.Outlined.SouthWest,
                        null, Modifier.size(16.dp), tint = color)
                    Text(caption, color = color, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 3,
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
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = color)
        }
        progress?.invoke()
    }
}

@Composable
private fun GoalProgress(goal: GoalUi, color: Color) {
    val progress by animateFloatAsState(goal.progress, tween(360))
    Spacer(Modifier.height(8.dp))
    LinearProgressIndicator({ progress }, Modifier.fillMaxWidth().height(6.dp), color = color,
        trackColor = color.copy(.17f), gapSize = 0.dp, drawStopIndicator = {})
    Spacer(Modifier.height(4.dp))
    AnimatedAmount(goal.savedValue, stringResource(R.string.overview_saved, goal.savedAmount, goal.totalAmount),
        style = MaterialTheme.typography.bodyMedium.copy(color = bubbleColors().ink))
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
            GoalProgress(goal, bubbleColors().action)
            Text(if (goal.isReached) stringResource(R.string.goal_reached) else
                stringResource(R.string.overview_remaining, goal.remainingAmount), fontWeight = FontWeight.SemiBold)
        }
    }
}
