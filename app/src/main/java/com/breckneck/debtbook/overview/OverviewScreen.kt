package com.breckneck.debtbook.overview

import android.text.format.DateFormat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.finance.limits.LimitRow
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.FinancePeriodLabel
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleDisplayFont
import com.breckneck.deptbook.domain.util.LedgerDate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone

internal enum class Section(val title: Int, val icon: ImageVector, val action: Action, val target: OverviewTarget) {
    FINANCES(R.string.finances, Icons.Outlined.DonutSmall, Action.OPEN_FINANCES, OverviewTarget.Finances),
    DEBTS(R.string.debts, Icons.AutoMirrored.Outlined.MenuBook, Action.OPEN_DEBTS, OverviewTarget.Debts()),
    GOALS(R.string.goals, Icons.Outlined.Flag, Action.OPEN_GOALS, OverviewTarget.Goals),
}

@Composable
internal fun OverviewScreen(
    state: OverviewState,
    insets: PaddingValues,
    active: Boolean,
    visit: Int,
    retry: () -> Unit,
    selectCurrency: (String) -> Unit,
    selectRange: (OverviewRange) -> Unit,
    navigate: (OverviewTarget) -> Unit,
) {
    var sheet by rememberSaveable { mutableStateOf<SurfaceName?>(null) }
    val data = state.data
    val list = rememberLazyListState()
    var loansExpanded by rememberSaveable { mutableStateOf(false) }
    var goalsExpanded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(data) {
        if (data != null) {
            if (sheet == SurfaceName.OVERVIEW_FINANCES && data.financeTotals.size < 2) sheet = null
            if (data.urgentLoans.size <= 3) loansExpanded = false
            if (data.urgentGoals.size <= 3) goalsExpanded = false
        }
    }
    TrackOverview(SurfaceName.OVERVIEW, active && sheet == null, visit) {
        BubbleScaffold(insets, tabs = { BubbleScreenTabs(MainTab.OVERVIEW) }) { padding ->
            CompositionLocalProvider(LocalClearance provides padding) {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    if (data == null) {
                        Column(
                            Modifier.widthIn(max = 932.dp).fillMaxWidth().padding(padding),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            GreetingHeader(null, state.greeting)
                            if (state.failed) {
                                val events = LocalEvents.current
                                Text(stringResource(R.string.overview_load_error), color = bubbleColors().muted)
                                BubbleOutlinedButton({
                                    events?.press(Action.RETRY)
                                    retry()
                                }, Modifier.exposure(Action.RETRY)) { Text(stringResource(R.string.form_retry)) }
                            } else {
                                BubbleListProgress()
                            }
                        }
                        return@BoxWithConstraints
                    }
                    val exit = rememberLoanExit(data, active, loansExpanded)
                    val wide = maxWidth >= 800.dp
                    val urgent = buildList {
                        if (data.urgentLoans.isNotEmpty() || exit != null) add(Section.DEBTS)
                        if (data.urgentGoals.isNotEmpty()) add(Section.GOALS)
                        if (exit?.goalsFirst ?: data.goalsFirst) reverse()
                    }
                    val filled = buildList {
                        if (data.hasFinances) add(Section.FINANCES)
                        if (data.debtTotals.isNotEmpty()) add(Section.DEBTS)
                        if (data.featured != null) add(Section.GOALS)
                    }
                    val sections = filled + Section.entries.filterNot {
                        it in filled || it == Section.GOALS && data.urgentGoals.isNotEmpty()
                    }
                    val show: (SurfaceName) -> Unit = { sheet = it }
                    val card: @Composable (Section) -> Unit = { section ->
                        if (section !in filled) EmptySection(section, navigate)
                        else when (section) {
                            Section.FINANCES -> FinanceCard(data, show, navigate)
                            Section.DEBTS -> DebtCard(data.debtTotals, show, navigate)
                            Section.GOALS -> GoalCard(requireNotNull(data.featured), navigate)
                        }
                    }
                    val deadlines: @Composable (Section) -> Unit = { section ->
                        if (section == Section.DEBTS) {
                            LoanDeadlineCard(data, exit, loansExpanded, { loansExpanded = it }, navigate)
                        } else {
                            DeadlineCard(section, data.urgentGoals, data.today, goalsExpanded, { goalsExpanded = it },
                                { requireNotNull(it.deadline) }, navigate, rowKey = { it.goalId }) { GoalRow(it, data.today, navigate) }
                        }
                    }
                    WithScrollClearance(padding) {
                        LazyColumn(
                            Modifier.widthIn(max = 932.dp).fillMaxSize().testTag("overviewList"),
                            state = list, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item("greeting") { GreetingHeader(data, state.greeting) }
                            if (wide) {
                                if (urgent.isNotEmpty()) item("urgent") {
                                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        urgent.forEach { section -> key(section) { Box(Modifier.weight(1f)) { deadlines(section) } } }
                                    }
                                }
                                item("sections") {
                                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        Column(Modifier.weight(1.12f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                            if (data.limits.isNotEmpty()) LimitCard(data, navigate)
                                            card(sections.first())
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                            sections.drop(1).forEach { section -> key(section) { card(section) } }
                                        }
                                    }
                                }
                            } else {
                                urgent.forEach { section -> item("urgent-$section") { deadlines(section) } }
                                if (data.limits.isNotEmpty()) item("limits") { LimitCard(data, navigate) }
                                sections.forEach { section -> item(section.name) { card(section) } }
                            }
                        }
                    }
                }
            }
        }
    }
    if (data != null && sheet != null) {
        OverviewSheets(requireNotNull(sheet), data, active, { sheet = it }, selectCurrency, selectRange, navigate)
    }
}

@Composable
internal fun SectionHeader(
    section: Section,
    navigate: (OverviewTarget) -> Unit,
    modifier: Modifier = Modifier,
    placement: Placement = Placement.HEADER,
    color: Color = bubbleColors().ink,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val title = when {
        placement != Placement.URGENT_HEADER -> section.title
        section == Section.DEBTS -> R.string.overview_urgent_debts
        else -> R.string.overview_urgent_goals
    }
    CardHeader(title, section.icon, section.action, { navigate(section.target) }, modifier, placement, color, enabled, trailing)
}

@Composable
private fun LimitCard(data: OverviewData, navigate: (OverviewTarget) -> Unit) {
    val events = LocalEvents.current
    val rows = remember(data) { data.limits.sortedBy { it.limit.currency != data.currency }.take(3) }
    BubbleGroup {
        CardHeader(R.string.limits_short, Icons.Outlined.AccountBalanceWallet, Action.OPEN_LIMITS,
            { navigate(OverviewTarget.Limits(rows.first().limit.currency)) },
            Modifier.padding(horizontal = 16.dp).padding(top = 4.dp),
        ) {
            if (rows.size < data.limits.size) {
                Text("${rows.size} / ${data.limits.size}", color = bubbleColors().muted)
            }
        }
        Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp)) {
            FinancePeriodLabel(FinancePeriod(FinanceInterval.MONTH, data.today))
        }
        rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(
                Modifier.padding(horizontal = 16.dp), color = bubbleColors().border,
            )
            key(row.category.id, row.limit.currency) {
                LimitRow(row, Modifier.exposure(Action.VIEW_LIMIT, Placement.LIMIT_CARD)) {
                    events?.press(Action.VIEW_LIMIT, Placement.LIMIT_CARD)
                    navigate(OverviewTarget.Limits(row.limit.currency, row.category.id))
                }
            }
        }
    }
}

@Composable
private fun CardHeader(
    title: Int,
    icon: ImageVector,
    action: Action,
    onClick: () -> Unit,
    modifier: Modifier,
    placement: Placement = Placement.HEADER,
    color: Color = bubbleColors().ink,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f, fill = false).heightIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .action(action, placement, enabled, onClick = onClick).semantics { heading() },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, Modifier.size(20.dp), tint = color)
            Text(stringResource(title), Modifier.weight(1f, fill = false), color, fontSize = 19.sp,
                fontFamily = bubbleDisplayFont,
                lineHeight = 24.sp, letterSpacing = (-.4).sp, fontWeight = FontWeight.SemiBold)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(19.dp), tint = color)
        }
        trailing?.invoke()
    }
}

@Composable
private fun EmptySection(section: Section, navigate: (OverviewTarget) -> Unit) {
    val events = LocalEvents.current
    val (hint, label, action) = when (section) {
        Section.FINANCES -> Triple(R.string.overview_expense_invite, R.string.finance_add_expense, Action.ADD_EXPENSE)
        Section.DEBTS -> Triple(R.string.overview_debt_invite, R.string.first_entry_add_debt, Action.ADD_DEBT)
        Section.GOALS -> Triple(R.string.overview_goal_invite, R.string.goal_create, Action.ADD_GOAL)
    }
    BubbleGroup {
        Column(Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 16.dp)) {
            SectionHeader(section, navigate, placement = Placement.EMPTY_HEADER)
            Text(stringResource(hint), color = bubbleColors().muted)
            Spacer(Modifier.height(12.dp))
            BubbleButton({
                events?.press(action, Placement.EMPTY_STATE)
                navigate(when (section) {
                    Section.FINANCES -> OverviewTarget.Expense
                    Section.DEBTS -> OverviewTarget.Debt
                    Section.GOALS -> OverviewTarget.Goal
                })
            }, Modifier.fillMaxWidth().exposure(action, Placement.EMPTY_STATE)) { Text(stringResource(label)) }
        }
    }
}

@Composable
internal fun displayDay(day: String, skeleton: String): String {
    val locale = regionalDateLocale()
    return remember(day, locale, skeleton) {
        val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
        SimpleDateFormat(pattern, locale).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(LedgerDate.pickerMillis(day)))
    }
}

@Composable
private fun GreetingHeader(data: OverviewData?, greeting: Greeting?) {
    Column {
        Text(displayDay(data?.today ?: LedgerDate.today(), "EEEEdMMMM").replaceFirstChar { it.titlecase() },
            color = bubbleColors().muted, fontSize = 14.sp)
        if (greeting != null) {
            val variants = when (greeting.part) {
                DayPart.MORNING -> R.array.overview_morning
                DayPart.DAY -> R.array.overview_day
                DayPart.EVENING -> R.array.overview_evening
                DayPart.NIGHT -> R.array.overview_night
            }
            BubbleRootTitle(stringArrayResource(variants)[greeting.index], fitWidth = true)
            if (data != null) Text(stringResource(data.hint(greeting.part)), color = bubbleColors().muted, fontSize = 16.sp)
        }
    }
}

internal fun OverviewData.hint(part: DayPart): Int {
    val debt = urgentLoans.firstOrNull()?.day?.compareTo(today)?.coerceIn(-1, 1) ?: 2
    val goal = urgentGoals.firstOrNull()?.deadline?.compareTo(today)?.coerceIn(-1, 1) ?: 2
    val finance = hasFinances
    val saving = featured?.isReached == false
    return when {
        debt == goal && debt < 2 -> R.string.overview_both
        goal < debt -> if (goal < 0) R.string.overview_late_goal else R.string.overview_soon_goal
        debt < goal -> if (debt < 0) R.string.overview_late_loan else R.string.overview_soon_loan
        !finance && debtTotals.isEmpty() && featured == null -> R.string.overview_first
        finance && part == DayPart.EVENING -> R.string.overview_evening_hint
        finance && part == DayPart.NIGHT -> R.string.overview_night_hint
        hasOpenLoans && saving -> R.string.overview_open_both
        hasOpenLoans -> R.string.overview_open_loans
        saving -> R.string.overview_open_goals
        finance -> R.string.overview_purchases
        else -> R.string.overview_done
    }
}
