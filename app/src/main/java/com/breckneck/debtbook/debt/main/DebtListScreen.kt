package com.breckneck.debtbook.debt.main

import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.AdScreen
import com.breckneck.debtbook.core.navigation.InlinePlacement
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.navigation.adSections
import com.breckneck.debtbook.core.navigation.rememberInlineBanner
import com.breckneck.debtbook.core.navigation.showFabLabel
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import com.breckneck.debtbook.core.onboarding.FirstAddTip
import com.breckneck.debtbook.core.onboarding.FirstEntryHint
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.DebtUpgradeHint
import com.breckneck.debtbook.debt.DebtUpgradeNotice
import com.breckneck.debtbook.debt.rememberDebtUpgradeHintTransition
import com.breckneck.debtbook.debt.PersonAvatar
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.deptbook.domain.model.CardMode
import com.breckneck.deptbook.domain.model.HumanDomain
import com.breckneck.deptbook.domain.util.Filter
import com.breckneck.deptbook.domain.util.LedgerDate
import java.math.BigDecimal

private val debtSearchButtonSize = 48.dp

internal fun BigDecimal.signedMoney(currency: String) = (if (signum() > 0) "+" else "") + financeMoney(currency)

@Composable
internal fun localDay(): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    var day by remember { mutableStateOf(LedgerDate.today()) }
    DisposableEffect(context) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context, intent: android.content.Intent) { day = LedgerDate.today() }
        }
        androidx.core.content.ContextCompat.registerReceiver(context, receiver, android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_DATE_CHANGED)
            addAction(android.content.Intent.ACTION_TIME_CHANGED)
            addAction(android.content.Intent.ACTION_TIMEZONE_CHANGED)
        }, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return day
}

@Composable
internal fun dueLabel(day: String, open: Boolean, today: String): String = when {
    open && day == today -> stringResource(R.string.debt_today)
    open && day == remember(today) { LedgerDate.dayFromPickerMillis(LedgerDate.pickerMillis(today) + 86_400_000L) } ->
        stringResource(R.string.debt_tomorrow)
    open && day < today -> stringResource(R.string.debt_overdue, regionalDate(day))
    else -> stringResource(R.string.due_date, regionalDate(day))
}

@Composable
internal fun DebtListScreen(
    vm: DebtViewModel,
    hostInsets: PaddingValues,
    visible: Boolean,
    claimAddTip: () -> Boolean,
    onCurrencyClick: (String) -> Unit,
    onPerson: (Int, String, String) -> Unit,
    onAdd: () -> Unit,
    onFilterLongClick: () -> Unit,
    onTick: () -> Unit,
) {
    val colors = bubbleColors()
    val today = localDay()
    val balance = vm.balance.observeAsState().value
    val cardAmounts by vm.cardAmounts.observeAsState(emptyMap())
    val topics by vm.availableUpgradeTopics.observeAsState()
    val guidance by vm.upgradeProgress.collectAsState()
    LaunchedEffect(visible, topics) {
        if (visible && topics != null) vm.recordFirstDebtListVisit()
    }
    val deadlines by vm.deadlines.observeAsState(emptyMap())
    val settled by vm.settled.observeAsState(emptySet())
    val people by vm.resultedHumanList.observeAsState(emptyList())
    val failed by vm.loadFailed.observeAsState(false)
    val searching by vm.isSearching.observeAsState(false)
    val bookEmpty by vm.isBookEmpty.observeAsState()
    val showEmptyState = bookEmpty == true && !searching && !failed
    val waitingForBook = bookEmpty == null && !searching && !failed
    val currencyHint = rememberDebtUpgradeHintTransition(
        R.string.debt_upgrade_open_currencies.takeIf {
            !searching && topics?.otherCurrencies == true && guidance?.showCurrencyHint == true
        },
    )
    val query by vm.query.collectAsState()
    val filter by (if (searching) vm.searchFilter else vm.humanFilter).observeAsState(Filter.ALL)
    val order = vm.humanOrder.observeAsState().value
    val orderOpen by vm.isSortDialogOpened.observeAsState(false)
    val peopleScroll = rememberLazyListState()
    val searchScroll = rememberLazyListState()
    val focus = LocalFocusManager.current
    val layoutDirection = LocalLayoutDirection.current

    fun closeSearch() {
        focus.clearFocus()
        vm.onStopSearch()
    }

    fun updateQuery(value: String) {
        vm.setSearchQuery(value)
        searchScroll.requestScrollToItem(0)
    }

    RouteBackHandler(enabled = searching, onBack = ::closeSearch)

    BubbleScaffold(
        hostInsets = hostInsets,
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        contentPadding = PaddingValues(
            start = 16.dp,
            top = if (searching) 0.dp else bubbleRootTitleTopPadding,
            end = 16.dp,
            bottom = 16.dp,
        ),
        topBar = if (searching) {
            {
                DebtListSearchBar(
                    hostInsets = hostInsets,
                    query = query,
                    onQueryChange = ::updateQuery,
                    onCloseSearch = ::closeSearch,
                )
            }
        } else null,
        statusBarScrim = true,
        floatingActionButton = if (searching) null else {
            {
                FirstAddTip(
                    claimAddTip,
                    sectionReady = showEmptyState || balance != null || failed,
                ) { tipVisible ->
                    BubbleAddFab(
                        stringResource(R.string.first_entry_add_debt), onAdd, Modifier.testTag("addHumanButton"),
                        showLabel = showFabLabel(), pulse = (showEmptyState || tipVisible) && visible,
                    )
                }
            }
        },
        tabs = if (searching) null else { { BubbleScreenTabs(MainTab.DEBTS) } },
    ) { padding ->
        val currency = balance?.currency ?: vm.selectedCurrency
        val after = InlinePlacement.people(people.size)
        val banner = rememberInlineBanner(
            AdScreen.Debts, padding,
            eligible = !searching && filter == Filter.ALL && !waitingForBook && !failed &&
                !showEmptyState && balance != null && after != null,
            topOverlay = debtSearchButtonSize,
        )
        LazyColumn(
            Modifier.fillMaxSize().testTag("peopleList"),
            state = if (searching) searchScroll else peopleScroll,
            contentPadding = padding,
        ) {
            if (!searching) item(key = "title") {
                BubbleRootTitle(
                    stringResource(R.string.debts),
                    Modifier.padding(end = debtSearchButtonSize, bottom = bubbleRootBalanceSpacing),
                )
            }
            if (waitingForBook) return@LazyColumn
            if (showEmptyState) {
                item(key = "emptyBook") {
                    Box(Modifier.fillMaxWidth().fillParentMaxHeight(.8f), contentAlignment = Alignment.Center) {
                        FirstEntryHint(FirstEntrySection.DEBTS)
                    }
                }
                return@LazyColumn
            }
            if (!searching) item(key = "balance") {
                val receivable = balance?.receivable
                val payable = balance?.payable?.abs()
                BalanceSummaryCard(
                    title = stringResource(R.string.debt_total),
                    balance = balance?.total,
                    formattedBalance = balance?.total?.signedMoney(currency) ?: "—",
                    currency = currency,
                    first = BalanceFlow(
                        stringResource(R.string.show_positive), receivable, receivable?.financeMoney(currency) ?: "—",
                        BalanceDirection.Incoming,
                    ),
                    second = BalanceFlow(
                        stringResource(R.string.show_negative), payable, payable?.financeMoney(currency) ?: "—",
                        BalanceDirection.Outgoing,
                    ),
                    onCurrencyClick = balance?.let { { onCurrencyClick(currency) } },
                    modifier = Modifier.testTag("debtBalance"),
                )
            }
            if (!searching) {
                item(key = "upgradeCurrencyHint") {
                    DebtUpgradeHint(
                        transition = currencyHint,
                        title = R.string.debt_upgrade_currency_hint,
                        description = R.string.debt_upgrade_currency_description,
                        dismissLabel = R.string.debt_upgrade_close_currency_hint,
                        onAction = { onCurrencyClick(currency) },
                        onDismiss = vm::dismissCurrencyHint,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
            item(key = "peopleHeader") {
                BubbleSectionTitle(stringResource(R.string.debt_people), Modifier.padding(top = 12.dp)) {
                    Row(Modifier.clip(CircleShape).combinedClickable(onClick = vm::onHumanSortDialogOpen,
                        onLongClick = onFilterLongClick).testTag("filterHumanButton")
                        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier
                            .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Tune, null, Modifier.size(16.dp), tint = colors.action)
                            Text(stringResource(R.string.order_by), Modifier.padding(start = 4.dp), color = colors.action,
                                style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
            item(key = "peopleFilters") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((choice, label) in listOf(Filter.ALL to R.string.show_all, Filter.POSITIVE to R.string.show_positive,
                        Filter.NEGATIVE to R.string.show_negative)) {
                        BubbleFilterChip(stringResource(label), filter == choice, { order?.let { vm.onSetHumanSort(choice, it) } })
                    }
                }
            }
            if (failed) item(key = "retry") { DebtListRetry(vm::setListStateLoading) }
            if (balance == null && !failed) item(key = "loading") { BubbleListProgress() }
            if (balance != null && people.isEmpty() && !failed) item(key = "empty") {
                BubbleGroup { Text(stringResource(if (searching && query.isNotBlank()) R.string.debt_empty_search else R.string.debt_empty_currency),
                    Modifier.fillMaxWidth().padding(22.dp), textAlign = TextAlign.Center, color = colors.muted) }
            }
            adSections(people.size, after, banner) { start, count ->
                items(count, key = { people[start + it].id }, contentType = { "person" }) { index ->
                    val person = people[start + index]
                    BubbleGroupedRow(index, count, Modifier.animateItem(
                        fadeInSpec = tween(180), placementSpec = null, fadeOutSpec = null,
                    )) {
                        DebtPersonRow(person, cardAmounts[person.id] ?: person.sumDebt, deadlines[person.id],
                            person.id in settled, today) { onPerson(person.id, person.currency, person.name) }
                    }
                }
            }
        }
        if (!searching && !showEmptyState && !waitingForBook) {
            BubbleIconButton(
                onClick = {
                    searchScroll.requestScrollToItem(0)
                    vm.onStartSearch()
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(
                    top = padding.calculateTopPadding(),
                    end = padding.calculateEndPadding(layoutDirection),
                ),
                diameter = debtSearchButtonSize,
                containerColor = colors.paper.copy(alpha = .82f),
            ) {
                Icon(Icons.Outlined.Search, stringResource(R.string.find_person))
            }
        }
    }
    guidance?.takeIf { visible && topics != null && it.showNotice }?.let {
        DebtUpgradeNotice(it.topics, vm::dismissUpgradeNotice)
    }
    if (orderOpen && order != null) {
        DebtPeopleOrderSheet(order, onDismiss = vm::onHumanSortDialogClose) { choice, rememberChoice ->
            vm.onSetHumanSort(filter, choice)
            if (rememberChoice) vm.saveHumanOrder(choice)
            onTick()
        }
    }
}

@Composable
private fun DebtPersonRow(
    person: HumanDomain,
    balance: BigDecimal,
    dueDay: String?,
    settled: Boolean,
    today: String,
    onClick: () -> Unit,
) {
    val colors = bubbleColors()
    val amount = balance.signedMoney(person.currency)
    val amountStyle = LocalTextStyle.current.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    val amountText: @Composable () -> Unit = {
        Text(amount, style = amountStyle, color = if (balance.signum() <= 0) colors.ink else colors.action)
    }
    val avatarSize = 38.dp
    val chevronSize = 18.dp
    val spacing = 10.dp
    val textMeasurer = rememberTextMeasurer()
    BoxWithConstraints(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .testTag("person-${person.id}").padding(14.dp),
    ) {
        // Inline amounts leave at least a third of the available text width to the name.
        val textWidth = (maxWidth - avatarSize - chevronSize - spacing * 3).coerceAtLeast(0.dp)
        val inlineAmount = !textMeasurer.measure(
            amount, style = amountStyle, maxLines = 1,
            constraints = Constraints(maxWidth = with(LocalDensity.current) { (textWidth * 2 / 3).roundToPx() }),
        ).hasVisualOverflow
        BubbleListRow(
            spacing = spacing,
            leading = { PersonAvatar(person.id, person.name, person.photo, size = avatarSize) },
            trailing = {
                if (inlineAmount) amountText()
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(chevronSize), tint = colors.muted)
            },
        ) {
            Text(person.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            Text(
                when {
                    person.cardMode == CardMode.JOURNAL -> stringResource(R.string.card_journal)
                    dueDay != null -> dueLabel(dueDay, true, today)
                    person.sumDebt.signum() == 0 && settled -> stringResource(R.string.repayment_closed)
                    else -> stringResource(R.string.debt_no_due)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (person.cardMode == CardMode.DEBTS && dueDay != null && dueDay < today) colors.overdue else colors.muted,
            )
            if (!inlineAmount) Box(Modifier.padding(top = 4.dp)) { amountText() }
        }
    }
}

@Composable
private fun DebtListSearchBar(
    hostInsets: PaddingValues,
    query: String,
    onQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
) {
    val colors = bubbleColors()
    val direction = LocalLayoutDirection.current

    Surface(
        modifier = Modifier.fillMaxWidth()
            .padding(
                start = hostInsets.calculateStartPadding(direction) + 16.dp,
                end = hostInsets.calculateEndPadding(direction) + 16.dp,
                top = hostInsets.calculateTopPadding() + bubbleRootTitleTopPadding,
                bottom = 8.dp,
            ).heightIn(min = debtSearchButtonSize)
            .dropShadow(CircleShape, BubbleElevation.PillShadow),
        shape = CircleShape,
        color = colors.headerBubble,
        border = BorderStroke(1.dp, colors.border),
    ) {
        BubbleSearchField(
            label = stringResource(R.string.find_person),
            query = query,
            onQueryChange = onQueryChange,
            onClearOrClose = { if (query.isEmpty()) onCloseSearch() else onQueryChange("") },
            modifier = Modifier.padding(start = 14.dp),
        )
    }
}

@Composable
private fun DebtListRetry(onRetry: () -> Unit) {
    BubbleOutlinedButton(onRetry) { Text(stringResource(R.string.history_retry)) }
}
