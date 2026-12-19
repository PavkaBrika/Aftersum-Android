package com.breckneck.debtbook.debt.details

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.SouthWest
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.AdScreen
import com.breckneck.debtbook.core.navigation.InlinePlacement
import com.breckneck.debtbook.core.navigation.adSections
import com.breckneck.debtbook.core.navigation.rememberInlineBanner
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.RaisedCardContent
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.bubbleAmount
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.debt.DebtOrderSheet
import com.breckneck.debtbook.debt.DebtUpgradeHint
import com.breckneck.debtbook.debt.PersonAvatar
import com.breckneck.debtbook.debt.main.dueLabel
import com.breckneck.debtbook.debt.main.localDay
import com.breckneck.debtbook.debt.main.signedMoney
import com.breckneck.debtbook.debt.rememberDebtUpgradeHintTransition
import com.breckneck.debtbook.debt.reminders.formatMinute
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.deptbook.domain.model.CardMode
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.JournalKind
import com.breckneck.deptbook.domain.model.JournalMovement
import com.breckneck.deptbook.domain.model.JournalSort
import com.breckneck.deptbook.domain.util.DebtOrderAttribute
import com.breckneck.deptbook.domain.util.Filter
import com.breckneck.deptbook.domain.util.MoneyDisplay
import java.math.BigDecimal
import kotlinx.coroutines.delay

private val actionSpacing = 4.dp
private val historyOrders = listOf(
    (DebtOrderAttribute.Date to true) to R.string.debt_order_date_newest,
    (DebtOrderAttribute.Date to false) to R.string.debt_order_date_oldest,
    (DebtOrderAttribute.CreationDate to true) to R.string.debt_order_created_newest,
    (DebtOrderAttribute.CreationDate to false) to R.string.debt_order_created_oldest,
    (DebtOrderAttribute.Sum to false) to R.string.debt_order_amount_highest,
    (DebtOrderAttribute.Sum to true) to R.string.debt_order_amount_lowest,
)

private val journalOrders = listOf(
    JournalSort.NEWEST to R.string.debt_order_date_newest,
    JournalSort.OLDEST to R.string.debt_order_date_oldest,
    JournalSort.HIGHEST_AMOUNT to R.string.debt_order_amount_highest,
    JournalSort.LOWEST_AMOUNT to R.string.debt_order_amount_lowest,
)

@Composable
internal fun DebtDetailsScreen(vm: DebtDetailsViewModel, hostInsets: PaddingValues, onBack: () -> Unit,
    onAdd: (Int, String, String) -> Unit, editPerson: () -> Unit, delete: () -> Unit, share: () -> Unit, onRecord: (Int) -> Unit,
    onDue: (Int) -> Unit, snackbar: SnackbarHostState) {
    val today = localDay()
    val compact = LocalConfiguration.current.screenHeightDp < 640
    val name by vm.humanName.observeAsState("")
    val photo by vm.humanPhoto.observeAsState()
    val currency = vm.humanCurrency.orEmpty()
    val balance by vm.overallSum.observeAsState()
    val journal by vm.journal.observeAsState()
    val mode by vm.cardMode.observeAsState()
    val inJournal = mode == CardMode.JOURNAL
    val modeTransition = updateTransition(inJournal && journal != null, label = "Card mode")
    // The popup keeps the actions it opened with while it animates out.
    var menuInJournal by remember { mutableStateOf(inJournal) }
    val hasJournalEntries = journal?.entries?.isNotEmpty() == true
    val debtScroll = rememberLazyListState()
    val journalScroll = rememberLazyListState()
    val state by vm.screenState.observeAsState(DebtDetailsState.LOADING)
    val busy by vm.isDeleting.observeAsState(false)
    val rows by vm.visibleDebtRows.observeAsState(emptyList())
    val repaymentToReveal by vm.repaymentToReveal.observeAsState()
    val journalRows by vm.visibleJournalRows.observeAsState(emptyList())
    val hasJournalTab = journal?.journalEntries?.isNotEmpty() == true
    val loans by vm.loans.observeAsState()
    val section by vm.section.observeAsState(DebtSection.OPEN)
    val guidance by vm.upgradeProgress.collectAsState()
    val adjustment by vm.openingAdjustment.observeAsState(BigDecimal.ZERO)
    val roundoff = remember(loans, adjustment, currency) {
        loans?.openingRoundoff(adjustment, currency) ?: BigDecimal.ZERO
    }
    val sum = journal?.displayBalance ?: balance?.minus(roundoff)
    val visibleAdjustment = adjustment - roundoff
    val ready = !busy && (state in listOf(DebtDetailsState.SUCCESS, DebtDetailsState.EMPTY) || (inJournal && journal != null))
    val inJournalTab = section == DebtSection.EARLY
    val historyHint = rememberDebtUpgradeHintTransition(
        if (ready && loans?.earlyEntries?.isNotEmpty() == true && guidance?.showEarlyEntriesHint == true) {
            if (inJournalTab) R.string.debt_upgrade_got_it else R.string.debt_upgrade_open_journal
        } else null,
    )
    val refreshFailed by vm.refreshFailed.observeAsState(false)
    val order by vm.debtOrder.observeAsState()
    val filter by vm.debtFilter.observeAsState(Filter.ALL)
    var sortOpen by rememberSaveable { mutableStateOf(false) }
    var journalSortOpen by rememberSaveable { mutableStateOf(false) }
    var journalSort by rememberSaveable { mutableStateOf(JournalSort.NEWEST) }
    var showLoading by remember { mutableStateOf(false) }
    // Suppress a flash on fast reads without holding up navigation or the data itself.
    LaunchedEffect(state) {
        showLoading = false
        if (state == DebtDetailsState.LOADING) {
            delay(100)
            showLoading = true
        }
    }
    val repaymentIndex = repaymentToReveal?.let { id -> rows.indexOfFirst { it.id == id } } ?: -1
    // Balance, hint and section controls precede the debt rows, with an optional retry item.
    val historyHeaderCount = (if (sum != null) 3 else 0) + (if (refreshFailed) 1 else 0)
    val colors = bubbleColors()
    BubbleScaffold(
        hostInsets = hostInsets,
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            BubbleTopBar(name, onBack, hostInsets,
                leadingTitle = {
                    vm.humanId?.let {
                        if (sum == null) Spacer(Modifier.size(28.dp))
                        else PersonAvatar(it, name, photo, size = 28.dp)
                    }
                }) { size ->
                BubbleActionsMenu(
                    stringResource(R.string.debt_manage), size, enabled = ready,
                    onOpen = { menuInJournal = inJournal },
                    leadingAction = {
                        IconButton(share, Modifier.size(48.dp).testTag("shareHumanButton"),
                            enabled = ready && journal?.movements?.isNotEmpty() == true) {
                            Icon(Icons.Filled.Share, stringResource(R.string.debt_share_short))
                        }
                    },
                ) { dismiss ->
                    if (menuInJournal) {
                        BubbleActionItem(stringResource(R.string.card_switch_to_debts), Icons.AutoMirrored.Outlined.ReceiptLong,
                            { dismiss(); vm.changeCardMode(CardMode.DEBTS) })
                        BubbleActionItem(stringResource(R.string.newdebt), Icons.Outlined.Add,
                            { dismiss(); vm.humanId?.let { onAdd(it, currency, name) } })
                        BubbleActionItem(stringResource(R.string.settled_debts), Icons.Outlined.Check,
                            { dismiss(); vm.showSettledDebts() })
                    } else {
                        BubbleActionItem(stringResource(R.string.card_switch_to_journal), Icons.AutoMirrored.Outlined.MenuBook,
                            { dismiss(); vm.changeCardMode(CardMode.JOURNAL) })
                    }
                    BubbleActionItem(stringResource(R.string.edit), Icons.Outlined.Edit, { dismiss(); editPerson() })
                    BubbleActionItem(stringResource(R.string.person_delete_action), Icons.Outlined.DeleteOutline,
                        { dismiss(); delete() }, destructive = true)
                }
            }
        },
        bottomAction = {
            if (sum != null) modeTransition.AnimatedContent(transitionSpec = { cardModeFade() }) { journalAction ->
                BubbleButton(
                    { if (journalAction) vm.openJournalDraft() else vm.humanId?.let { onAdd(it, currency, name) } },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = actionSpacing)
                        .testTag(if (journalAction) "addJournalEntry" else "addDebtButton"),
                    enabled = ready && journalAction == inJournal,
                ) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Text(stringResource(if (journalAction) R.string.journal_add_entry else R.string.newdebt), Modifier.padding(start = 8.dp))
                }
            }
        },
    ) { padding ->
        val after = remember(rows) { InlinePlacement.loans(rows) }
        val banner = rememberInlineBanner(
            AdScreen.Person, padding, footerGap = actionSpacing,
            eligible = !inJournal && !inJournalTab && filter == Filter.ALL &&
                state == DebtDetailsState.SUCCESS && !refreshFailed && after != null,
        )
        val bannerBeforeTarget = banner != null && after != null && repaymentIndex >= after
        LaunchedEffect(section, repaymentToReveal, repaymentIndex, historyHeaderCount, bannerBeforeTarget) {
            val id = repaymentToReveal ?: return@LaunchedEffect
            if (section == DebtSection.SETTLED && repaymentIndex >= 0) {
                debtScroll.requestScrollToItem(historyHeaderCount + repaymentIndex + if (bannerBeforeTarget) 1 else 0)
                vm.onRepaymentRevealed(id)
            }
        }
        modeTransition.AnimatedContent(
            Modifier.fillMaxSize(),
            transitionSpec = { cardModeFade() },
        ) { journalBody ->
            val currentJournal = journal
            val ready = ready && journalBody == inJournal
            if (journalBody && currentJournal != null) {
                CardJournalList(currentJournal, journalSort, currency, ready, padding, journalScroll,
                    refreshFailed = refreshFailed, onRetry = vm::retry,
                    sortButton = {
                        HistorySortButton("journalSortButton", ready && currentJournal.movements.isNotEmpty()) {
                            journalSortOpen = true
                        }
                    },
                ) { movement ->
                    when (movement.kind) {
                        JournalKind.EARLY, JournalKind.ENTRY -> vm.openJournalDraft(movement)
                        JournalKind.LOAN, JournalKind.REPAYMENT -> onRecord(movement.id)
                    }
                }
            } else LazyColumn(Modifier.fillMaxSize().testTag("personHistory"), state = debtScroll, contentPadding = padding) {
                sum?.let { balance ->
                    item(key = "personBalance") {
                        PersonDebtBalance(balance, currency, compact, hasJournalEntries, visibleAdjustment)
                    }
                    item(key = "upgradeEarlyEntriesHint") {
                        DebtUpgradeHint(
                            transition = historyHint,
                            title = R.string.debt_upgrade_history_hint,
                            description = R.string.debt_upgrade_history_description,
                            dismissLabel = R.string.debt_upgrade_close_history_hint,
                            onAction = {
                                if (inJournalTab) vm.completeEarlyEntriesHint()
                                else vm.onDebtSectionClick(DebtSection.EARLY)
                            },
                            onDismiss = vm::completeEarlyEntriesHint,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                    item(key = "debtSections") {
                        DebtHistoryControls(section, hasJournalTab, ready,
                            vm::onDebtSectionClick, Modifier.fillMaxWidth().padding(top = 10.dp),
                            sortButton = { HistorySortButton("sortButton", ready && order != null) { sortOpen = true } },
                        ) {
                            for ((choice, label) in listOf(Filter.ALL to R.string.show_all, Filter.POSITIVE to R.string.show_positive,
                                Filter.NEGATIVE to R.string.show_negative)) {
                                BubbleFilterChip(stringResource(label), filter == choice, {
                                    order?.let { vm.onSetDebtSort(choice, it) }
                                }, Modifier.testTag("historyFilter-${choice.name}"), enabled = ready)
                            }
                        }
                    }
                }
                if (sum != null && inJournalTab) item(key = "continueAsJournal") {
                    ContinueAsJournal(ready) { vm.changeCardMode(CardMode.JOURNAL) }
                }
                if (refreshFailed) item(key = "historyRefreshError") {
                    Text(stringResource(R.string.debt_history_refresh_failed), color = colors.danger)
                    BubbleOutlinedButton(vm::retry) { Text(stringResource(R.string.history_retry)) }
                }
                when (state) {
                    DebtDetailsState.ERROR -> item { BubbleOutlinedButton(vm::retry) { Text(stringResource(R.string.history_retry)) } }
                    DebtDetailsState.LOADING -> if (showLoading) item {
                        LinearProgressIndicator(Modifier.fillMaxWidth().testTag("personHistoryLoading"))
                    }
                    DebtDetailsState.EMPTY -> item {
                        val message = when (section) {
                            DebtSection.OPEN -> R.string.no_open_debts
                            DebtSection.SETTLED -> R.string.no_settled_debts
                            DebtSection.EARLY -> R.string.journal_no_matching_entries
                        }
                        Text(stringResource(message), Modifier.testTag("emptyDebtsLayout"), color = colors.muted)
                    }
                    DebtDetailsState.SUCCESS -> if (inJournalTab) {
                        journalMovementItems(journalRows, currency, ready,
                            rowTag = { if (it.kind == JournalKind.EARLY) "record-${it.id}" else "journal-${it.key}" },
                        ) { row ->
                            if (row.kind == JournalKind.EARLY) onRecord(row.id) else vm.openJournalDraft(row)
                        }
                    } else adSections(rows.size, after, banner, gap = 8.dp) { start, count ->
                        items(count, key = { rows[start + it].id }) { index ->
                            val row = rows[start + index]
                            val loan = loans?.loan(row.id)
                            // Resizing the hint already moves every row in the lazy layout.
                            val rowMotion = if (historyHint.isRunning || historyHint.currentState != historyHint.targetState) {
                                Modifier.animateItem(placementSpec = null)
                            } else {
                                Modifier.animateItem()
                            }
                            if (loan != null) {
                                LoanCard(
                                    row, loan.remaining, currency, today, ready, rowMotion,
                                    repay = { vm.openRepayment(row) },
                                    actions = { onRecord(row.id) },
                                    due = { onDue(row.id) },
                                    compact = compact,
                                )
                            } else {
                                HistoryEntry(row, currency, enabled = ready, modifier = rowMotion) {
                                    onRecord(row.id)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (sortOpen && !inJournal) order?.let { current ->
        DebtOrderSheet(stringResource(R.string.debt_history_order), current, historyOrders, { sortOpen = false }) { choice, rememberChoice ->
            vm.onSetDebtSort(filter, choice)
            if (rememberChoice) vm.saveDebtOrder(choice)
        }
    }
    if (journalSortOpen && inJournal) {
        DebtOrderSheet(stringResource(R.string.debt_history_order), journalSort, journalOrders,
            onDismiss = { journalSortOpen = false }, allowRememberChoice = false,
        ) { choice, _ ->
            if (choice != journalSort) journalScroll.requestScrollToItem(0)
            journalSort = choice
        }
    }
}

private fun AnimatedContentTransitionScope<Boolean>.cardModeFade() = (fadeIn(tween(180, delayMillis = 70)) togetherWith fadeOut(tween(110))).using(null)

@Composable
private fun HistorySortButton(tag: String, enabled: Boolean, onClick: () -> Unit) {
    BubbleIconButton(onClick, Modifier.testTag(tag), enabled = enabled) {
        Icon(Icons.Outlined.Tune, stringResource(R.string.debt_history_order), Modifier.size(19.dp))
    }
}

@Composable
private fun DebtHistoryControls(section: DebtSection, hasJournalEntries: Boolean, enabled: Boolean,
    select: (DebtSection) -> Unit, modifier: Modifier = Modifier, sortButton: @Composable () -> Unit,
    filters: @Composable FlowRowScope.() -> Unit) {
    val colors = bubbleColors()
    val sections = if (hasJournalEntries) DebtSection.entries else listOf(DebtSection.OPEN, DebtSection.SETTLED)
    val labels = sections.associateWith { tab ->
        stringResource(when (tab) {
            DebtSection.OPEN -> R.string.open_debts
            DebtSection.SETTLED -> R.string.settled_debts
            DebtSection.EARLY -> R.string.card_journal
        })
    }
    val preferredStyle = MaterialTheme.typography.labelLarge
    val compactStyle = preferredStyle.copy(fontSize = 12.sp)
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelPadding = 8.dp
    val horizontalPadding = 8.dp + labelPadding * (sections.size * 2)
    val selected = section.takeIf(sections::contains) ?: DebtSection.OPEN
    val scroll = rememberScrollState()
    val selectedTab = remember { BringIntoViewRequester() }

    fun requiredLabelWidth(style: TextStyle): Int {
        fun lineWidth(text: String) = textMeasurer.measure(text, style = style, maxLines = 1).size.width
        // Find the narrowest split into two intact lines for each translated label.
        return labels.values.maxOf { label ->
            label.indices.filter { label[it].isWhitespace() }.minOfOrNull { split ->
                maxOf(lineWidth(label.substring(0, split)), lineWidth(label.substring(split + 1)))
            } ?: lineWidth(label)
        }
    }

    BoxWithConstraints(modifier) {
        val gap = 6.dp
        val sortWidth = 48.dp
        fun labelWidth(width: Dp) =
            with(density) { ((width - horizontalPadding).toPx() / sections.size).toInt() }
        val preferredWidth = requiredLabelWidth(preferredStyle)
        val compactWidth = requiredLabelWidth(compactStyle)
        val inlineWidth = maxWidth - sortWidth - gap
        val sortBesideTabs = labelWidth(inlineWidth) >= minOf(preferredWidth, compactWidth)
        val available = labelWidth(if (sortBesideTabs) inlineWidth else maxWidth)
        val useCompactLabels = preferredWidth > available && compactWidth <= available
        val needsScroll = preferredWidth > available && !useCompactLabels
        val tabsModifier = if (needsScroll) {
            val width = with(density) { (preferredWidth + 1).toDp() } * sections.size + horizontalPadding
            Modifier.horizontalScroll(scroll).width(width)
        } else {
            Modifier.fillMaxWidth()
        }

        LaunchedEffect(selected, needsScroll, maxWidth) {
            if (needsScroll) {
                withFrameNanos { }
                selectedTab.bringIntoView()
            }
        }
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gap)) {
                BubbleDirectionTabs(
                    sections, selected, colors.action, enabled, select,
                    modifier = Modifier.weight(1f).testTag("debtHistoryTabs").then(tabsModifier),
                    tabModifier = { tab ->
                        val tag = when (tab) {
                            DebtSection.OPEN -> "openDebtsTab"
                            DebtSection.SETTLED -> "settledDebtsTab"
                            DebtSection.EARLY -> "journalTab"
                        }
                        Modifier.testTag(tag).then(
                            if (tab == selected && needsScroll) Modifier.bringIntoViewRequester(selectedTab) else Modifier
                        )
                    },
                ) { tab, active ->
                    Text(labels.getValue(tab), Modifier.padding(horizontal = labelPadding, vertical = 6.dp),
                        color = if (active) colors.onAction else colors.ink, textAlign = TextAlign.Center,
                        style = if (useCompactLabels) compactStyle else preferredStyle)
                }
                if (sortBesideTabs) sortButton()
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gap)) {
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(gap), content = filters)
                if (!sortBesideTabs) sortButton()
            }
        }
    }
}

@Composable
internal fun PersonDebtBalance(
    balance: BigDecimal,
    currency: String,
    compact: Boolean,
    hasJournalEntries: Boolean = false,
    adjustment: BigDecimal = BigDecimal.ZERO,
    receivableLabel: Int = R.string.show_positive,
) {
    val colors = bubbleColors()
    val (label, container, ink) = when (balance.signum()) {
        1 -> Triple(receivableLabel, colors.mint, colors.onMint)
        -1 -> Triple(R.string.show_negative, colors.outgoingContainer, colors.outgoingOnPaper)
        else -> Triple(R.string.debt_person_balance, colors.fill, colors.ink)
    }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("personBalanceCard"),
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
        contentColor = ink,
        shadowElevation = BubbleElevation.Card,
    ) {
        RaisedCardContent {
            Column(Modifier.padding(horizontal = 18.dp, vertical = if (compact) 10.dp else 18.dp)) {
                val balanceLabel = if (hasJournalEntries) R.string.card_balance else label
                val amount = if (hasJournalEntries) balance else balance.abs()
                val formatted = if (hasJournalEntries) amount.signedMoney(currency) else amount.financeMoney(currency)
                Text("${stringResource(balanceLabel)} · $currency", style = MaterialTheme.typography.labelLarge)
                val typography = MaterialTheme.typography
                val amountStyle = if (compact) typography.headlineSmall else typography.displaySmall
                AnimatedAmount(amount, formatted, style = amountStyle.bubbleAmount())
                if (adjustment.signum() != 0) {
                    val value = MoneyDisplay.formatExact(adjustment, currency)
                    Text(
                        stringResource(R.string.opening_adjustment, if (adjustment.signum() > 0) "+$value" else value, currency),
                        style = typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
internal fun HistoryEntry(
    row: DebtDomain,
    currency: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val colors = bubbleColors()
    val early = row.repaymentOfId == null
    val sign = row.sum.signum()
    val amountColor = when {
        early && sign > 0 -> colors.onMint
        early && sign < 0 -> colors.outgoingOnPaper
        else -> colors.ink
    }
    BubbleGroup(modifier.padding(start = if (early) 0.dp else 16.dp, top = 2.dp, bottom = 2.dp)) {
        val click = if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier
        BubbleListRow(click.testTag("record-${row.id}").padding(12.dp),
            leading = { Icon(if (sign < 0) Icons.Outlined.SouthWest else Icons.Outlined.NorthEast,
                null, Modifier.background(colors.fill, CircleShape).padding(8.dp).size(16.dp)) },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.sum.signedMoney(currency), color = amountColor, fontWeight = FontWeight.SemiBold)
                    if (onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.muted)
                }
            }) {
            if (!early) {
                Text(stringResource(row.historyTitle()), style = MaterialTheme.typography.titleSmall)
            }
            Text(
                regionalDate(row.date),
                style = if (early) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
                color = if (early) colors.ink else colors.muted,
            )
            row.info?.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
internal fun LoanCard(
    row: DebtDomain,
    rest: BigDecimal,
    currency: String,
    today: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    repay: () -> Unit,
    actions: (() -> Unit)? = null,
    due: (() -> Unit)? = null,
    compact: Boolean = false,
    primaryRepayment: Boolean = false,
) {
    val colors = bubbleColors()
    val principal = row.sum.abs()
    val lent = row.sum.signum() > 0
    val accent = if (lent) colors.onMint else colors.outgoingOnPaper
    val accentContainer = if (lent) colors.mint else colors.outgoingContainer
    val actionLabel = stringResource(R.string.debt_record_actions)
    val click = if (actions != null) {
        Modifier.clickable(enabled = enabled, role = Role.Button, onClickLabel = actionLabel, onClick = actions)
    } else Modifier
    val verticalPadding = if (compact) 8.dp else 14.dp
    BubbleGroup(modifier.padding(vertical = 4.dp)) {
        Column(Modifier.fillMaxWidth().then(click)
            .testTag("record-${row.id}").padding(horizontal = 14.dp, vertical = verticalPadding),
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val badgeWidth = maxWidth * .48f
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(row.historyTitle()), color = accent,
                            style = MaterialTheme.typography.titleMedium.bubbleHeading())
                        row.info?.takeIf(String::isNotBlank)?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                        }
                    }
                    if (principal.signum() > 0) {
                        val day = row.dueDay
                        val closed = rest.signum() == 0
                        val overdue = !closed && day != null && day < today
                        val label = when {
                            closed -> stringResource(R.string.repayment_closed)
                            day != null -> dueLabel(day, true, today)
                            else -> stringResource(R.string.debt_no_due)
                        }
                        if (closed) {
                            Row(Modifier.widthIn(max = badgeWidth).background(colors.mint, CircleShape).padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Check, null, Modifier.size(14.dp), tint = colors.onMint)
                                Text(label, Modifier.padding(start = 4.dp), color = colors.onMint,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        } else if (due != null) TextButton(due, enabled = enabled, modifier = Modifier.widthIn(max = badgeWidth).testTag("loanDue-${row.id}"),
                            contentPadding = PaddingValues(horizontal = 8.dp), colors = ButtonDefaults.textButtonColors(
                                containerColor = if (overdue) colors.overdueContainer else colors.fill,
                                contentColor = if (overdue) colors.overdue else colors.onMint)) {
                            Icon(Icons.Outlined.DateRange, null, Modifier.size(14.dp))
                            Text(label, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (actions != null) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = colors.muted)
                    }
                }
            }
            Column(Modifier.testTag("historyDebtDates")) {
                Text(regionalDate(row.date), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                if (!row.reminderDelivered && row.reminderMinute != null && rest.signum() > 0 && row.dueDay.orEmpty() >= today) {
                    Text(stringResource(R.string.due_reminder_on) + " · " + formatMinute(row.reminderMinute!!))
                }
            }
            if (principal.signum() > 0) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("loanRemaining-${row.id}"),
                    shape = MaterialTheme.shapes.large,
                    color = accentContainer,
                    contentColor = accent,
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = if (compact) 6.dp else 10.dp)) {
                        Text(stringResource(if (lent) R.string.debt_remaining_to_receive else R.string.debt_remaining_to_repay),
                            style = MaterialTheme.typography.labelLarge)
                        val typography = MaterialTheme.typography
                        val amountStyle = if (compact) typography.titleLarge else typography.headlineMedium
                        AnimatedAmount(rest, rest.financeMoney(currency), style = amountStyle.bubbleAmount())
                    }
                }
                val paid = principal - rest
                val target = paid.divide(principal, java.math.MathContext.DECIMAL64).toFloat()
                var lastProgress by rememberSaveable { mutableFloatStateOf(target) }
                val progress = rememberAnimatedProgress(target, { lastProgress = it }, initialProgress = lastProgress)
                AnimatedLinearProgressIndicator(progress, Modifier.fillMaxWidth().testTag("repaymentProgress-${row.id}"),
                    color = accent, trackColor = colors.fill)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.debt_repaid, MoneyDisplay.formatExact(paid, currency), currency),
                        style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    Text(stringResource(R.string.debt_out_of, principal.financeMoney(currency)),
                        style = MaterialTheme.typography.bodySmall, color = colors.muted)
                }
            } else Text(row.sum.signedMoney(currency))
        }
        if (rest.signum() > 0) {
            BubbleButton(repay, Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = verticalPadding)
                .testTag("repay-${row.id}"), enabled = enabled, colors = ButtonDefaults.buttonColors(
                    containerColor = if (primaryRepayment) colors.action else accentContainer,
                    contentColor = if (primaryRepayment) colors.onAction else accent)) {
                Icon(if (lent) Icons.Outlined.SouthWest else Icons.Outlined.NorthEast, null, Modifier.size(16.dp))
                Text(stringResource(R.string.debt_repay), Modifier.padding(start = 6.dp))
            }
        }
    }
}
