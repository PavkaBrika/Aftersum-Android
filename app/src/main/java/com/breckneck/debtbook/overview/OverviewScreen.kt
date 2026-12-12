package com.breckneck.debtbook.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.planning.LedgerState
import com.breckneck.debtbook.core.planning.PlanHint
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.PersonAvatar
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.main.dateRangeLabel
import com.breckneck.debtbook.finance.tools.LimitRow
import com.breckneck.debtbook.goal.main.mapper.formatGoalMoney
import com.breckneck.deptbook.domain.model.BookOverview
import com.breckneck.deptbook.domain.model.DatedLoan
import com.breckneck.deptbook.domain.model.GoalDeadline
import com.breckneck.deptbook.domain.util.Filter

@Composable
internal fun OverviewScreen(
    state: LedgerState<BookOverview>,
    insets: PaddingValues,
    retry: () -> Unit,
    chooseCurrency: (BookOverview) -> Unit,
    openLoan: (DatedLoan) -> Unit,
    openLimit: (String, Int) -> Unit,
    openGoal: (Int) -> Unit,
    openDebts: (String, Filter) -> Unit,
    openExpenses: (BookOverview) -> Unit,
    create: (MainTab, BookOverview) -> Unit,
) {
    val colors = bubbleColors()
    val book = state.data
    BubbleScaffold(
        hostInsets = insets,
        contentPadding = PaddingValues(start = 16.dp, top = bubbleRootTitleTopPadding, end = 16.dp, bottom = 16.dp),
        tabs = { BubbleScreenTabs(MainTab.OVERVIEW) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().testTag("overviewList"),
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "title") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        BubbleRootTitle(stringResource(R.string.overview_title))
                        if (book != null) PlanHint(regionalDate(book.today))
                    }
                    if (book != null) {
                        BubbleBalanceCurrencyButton(
                            book.currency, { chooseCurrency(book) },
                            BubbleBalancePalette(colors.headerBubble, colors.ink, colors.muted, colors.border),
                        )
                    }
                }
            }
            if (state.failed) {
                item { BubbleOutlinedButton(retry) { Text(stringResource(R.string.history_retry)) } }
                return@LazyColumn
            }
            if (book == null) {
                item { ShimmerListPlaceholder(rowCount = 2, rowHeight = 118.dp) }
                return@LazyColumn
            }
            if (book.empty) {
                item {
                    BubbleSectionTitle(stringResource(R.string.overview_start), Modifier.padding(top = 16.dp))
                    PlanHint(stringResource(R.string.overview_hint, book.currency), Modifier.padding(vertical = 10.dp))
                }
                for ((destination, label) in listOf(
                    MainTab.DEBTS to R.string.first_entry_add_debt,
                    MainTab.FINANCES to R.string.finance_add_expense,
                    MainTab.GOALS to R.string.goal_create,
                )) {
                    item(key = destination.key) {
                        BubbleOutlinedButton({ create(destination, book) }, Modifier.fillMaxWidth()) {
                            Text(stringResource(label))
                        }
                    }
                }
                return@LazyColumn
            }
            book.urgent?.let { loan ->
                item(key = "urgent") { OverviewLoan(loan, book.today, Modifier.animateItem(), openLoan) }
            }
            if (book.expensesFirst) spending(book, openExpenses)
            book.priorityLimit?.let { row ->
                item(key = "limits") {
                    Column(Modifier.animateItem()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.limits_title), Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                            )
                            TextButton({ openLimit(book.currency, -1) }) {
                                Text(stringResource(R.string.overview_limits, book.limitCount), color = colors.action)
                            }
                        }
                        BubbleGroup(Modifier.testTag("overviewLimit")) {
                            LimitRow(row) { openLimit(book.currency, row.limit.categoryId) }
                        }
                    }
                }
            }
            if (book.chooseLimit) item(key = "chooseLimit") {
                BubbleOutlinedButton({ openLimit(book.currency, -1) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.overview_choose_limit))
                }
            }
            book.goal?.let { goal ->
                item(key = "goal") { OverviewGoal(goal, book.today, Modifier.animateItem()) { openGoal(goal.goal.id) } }
            }
            if (book.showDebts) item(key = "debts") {
                BubbleGroup(Modifier.animateItem()) {
                    for ((filter, label, total) in listOf(
                        Triple(Filter.NEGATIVE, R.string.show_negative, book.payable),
                        Triple(Filter.POSITIVE, R.string.show_positive, book.receivable),
                    )) {
                        BubbleValueRow(
                            stringResource(label), total.financeMoney(book.currency),
                            Modifier.testTag("overview-${filter.name}").clickable(role = Role.Button) { openDebts(book.currency, filter) },
                        )
                        if (filter == Filter.NEGATIVE) HorizontalDivider(color = colors.border)
                    }
                }
            }
            book.upcoming?.let { loan ->
                item(key = "upcoming") { OverviewLoan(loan, book.today, Modifier.animateItem(), openLoan) }
            }
            if (!book.expensesFirst) spending(book, openExpenses)
        }
    }
}

private fun LazyListScope.spending(book: BookOverview, onOpen: (BookOverview) -> Unit) {
    val amount = book.expenses ?: return
    item(key = "expenses") {
        BubbleBalanceCard(
            title = stringResource(R.string.overview_spending),
            balance = amount.financeMoney(book.currency),
            balanceValue = amount,
            size = BubbleBalanceCardSize.Regular,
            modifier = Modifier.animateItem().testTag("overviewExpenses").clickable(role = Role.Button) { onOpen(book) },
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(book.days.dateRangeLabel(LocalContext.current), Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
        }
    }
}

@Composable
private fun OverviewLoan(loan: DatedLoan, today: String, modifier: Modifier, open: (DatedLoan) -> Unit) {
    val colors = bubbleColors()
    val overdue = loan.dueDay < today
    val person = loan.person
    val direction = stringResource(if (loan.payable) R.string.show_negative else R.string.show_positive)
    val day = regionalDate(loan.dueDay)
    BubbleGroup(modifier) {
        BubbleListRow(
            Modifier.testTag("overviewLoan-${loan.id}").clickable(role = Role.Button) { open(loan) }.padding(14.dp),
            leading = { PersonAvatar(person.id, person.photo) },
            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.muted) },
        ) {
            Text(
                stringResource(if (overdue) R.string.overview_overdue else R.string.overview_due, day),
                style = MaterialTheme.typography.labelLarge, color = if (overdue) colors.danger else colors.muted,
            )
            Text("$direction · ${person.name}", style = MaterialTheme.typography.titleMedium)
            Text(
                loan.loan.remaining.financeMoney(person.currency), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold, color = if (overdue) colors.danger else colors.ink,
            )
            loan.loan.original.info?.takeIf(String::isNotBlank)?.let { PlanHint(it) }
        }
    }
}

@Composable
private fun OverviewGoal(target: GoalDeadline, today: String, modifier: Modifier, open: () -> Unit) {
    val colors = bubbleColors()
    val goal = target.goal
    val deadline = target.day?.let {
        stringResource(if (it < today) R.string.goal_due_overdue else R.string.goal_due_by, regionalDate(it))
    } ?: stringResource(R.string.overview_no_deadline)
    BubbleGroup(modifier) {
        BubbleListRow(
            Modifier.testTag("overviewGoal").clickable(role = Role.Button, onClick = open).padding(14.dp),
            leading = {
                Box(Modifier.size(38.dp).background(colors.mint, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Flag, null, tint = colors.onMint)
                }
            },
            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.muted) },
        ) {
            Text(stringResource(R.string.overview_goal), style = MaterialTheme.typography.labelLarge, color = colors.muted)
            Text(goal.name, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.overview_remaining, target.remaining.formatGoalMoney(goal.currency, exact = true)),
                style = MaterialTheme.typography.titleLarge,
            )
            PlanHint(deadline, error = target.day?.let { it < today } == true)
        }
    }
}
