package com.breckneck.debtbook.debt.create

import com.breckneck.debtbook.common.MoneyRegion
import com.breckneck.debtbook.core.navigation.DebtForm
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.reminders.DebtReminders
import com.breckneck.debtbook.finance.financeActionColors
import com.breckneck.deptbook.domain.model.CardMode
import com.breckneck.deptbook.domain.util.DebtReminderPolicy
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.LedgerDate
import kotlinx.coroutines.launch

@Composable
internal fun CreateDebtScreen(vm: CreateDebtViewModel, hostInsets: PaddingValues, args: DebtForm,
    back: () -> Unit, feedback: () -> Unit,
    onCurrencyClick: (String) -> Unit, saved: (SavedDebtOwner, Boolean) -> Unit) {
    val context = LocalContext.current
    val colors = bubbleColors()
    val focus = LocalFocusManager.current
    val personId = args.idHuman
    val debtId = args.idDebt
    val previous = args.sum?.toBigDecimalOrNull()
    val availablePeople by vm.availablePeople.observeAsState(emptyList())
    val selectedPersonId by vm.selectedPersonId.observeAsState()
    val selectedPerson = availablePeople.firstOrNull { it.id == selectedPersonId }
    val draftCurrency by vm.currency.observeAsState("")
    val name = rememberTextFieldState(args.name.orEmpty())
    val draftName = name.text.toString().trim()
    val exactMatches = remember(availablePeople, draftName, draftCurrency) {
        availablePeople.matchingDebtOwners(draftName, draftCurrency)
    }
    val fromList = personId <= 0
    val owner = if (selectedPersonId != null) selectedPerson else exactMatches.singleOrNull()
    val currency = owner?.currency ?: draftCurrency
    val ownerId = if (fromList) owner?.id ?: -1 else personId
    val newPerson = fromList && selectedPersonId == null && exactMatches.isEmpty()
    val existingJournal = fromList && owner?.cardMode == CardMode.JOURNAL
    var createJournal by rememberSaveable { mutableStateOf(false) }
    var journalDebtOwnerId by rememberSaveable { mutableStateOf<Int?>(null) }
    val newJournal = newPerson && createJournal
    val journalEntry = newJournal || (existingJournal && journalDebtOwnerId != owner.id)
    val amount = rememberTextFieldState(previous?.abs()?.let { DecimalInput.format(it, currency = currency, locale = MoneyRegion.locale) }.orEmpty())
    val note = rememberTextFieldState(args.info.orEmpty())
    var positive by rememberSaveable { mutableStateOf((previous?.signum() ?: 1) >= 0) }
    var showFieldErrors by rememberSaveable { mutableStateOf(false) }
    val busy by vm.isSaving.observeAsState(false)
    val failed by vm.saveError.observeAsState(false)
    val savedOwner by vm.savedOwner.observeAsState()
    val loadingPhoto by vm.loadingPhoto.observeAsState(false)
    val date by vm.date.observeAsState()
    val dueDay by vm.dueDay.observeAsState()
    val entryDay = date ?: LedgerDate.today()
    val invalidDueDay = !journalEntry && vm.hasDueChange &&
        dueDay?.let { !DebtReminderPolicy.canSetDueDay(entryDay, it) } == true
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val nameRequester = remember { BringIntoViewRequester() }
    val amountRequester = remember { BringIntoViewRequester() }
    val amountText = amount.text.toString()
    val parsed = DecimalInput.parse(amountText, currency, previous?.abs(), locale = MoneyRegion.locale)
    val precisionError = fromList && parsed == null && DecimalInput.exceedsPrecision(amountText, currency, locale = MoneyRegion.locale)
    val amountError = when {
        amountText.isBlank() -> R.string.debt_amount_required
        parsed == null || parsed.signum() < 0 -> R.string.invalid_decimal_amount
        parsed.signum() == 0 -> R.string.zerodebt
        else -> null
    }
    val nameMissing = name.text.isBlank() && ownerId <= 0
    val directionColors = financeActionColors(if (positive) FinanceCategoryState.INCOME else FinanceCategoryState.EXPENSE)
    val saveFill by animateColorAsState(directionColors.containerColor, tween(200), label = "Save debt background")
    val saveInk by animateColorAsState(directionColors.contentColor, tween(200), label = "Save debt color")
    val amountContainer by animateColorAsState(if (positive) colors.mint else colors.outgoingContainer, tween(200), label = "Debt amount background")
    val amountInk by animateColorAsState(if (positive) colors.onMint else colors.outgoingOnPaper, tween(200), label = "Debt amount color")
    val active = LocalRouteActive.current
    RouteBackHandler(enabled = busy || savedOwner != null) {}
    LaunchedEffect(savedOwner, active) {
        if (active) savedOwner?.let { saved(it, positive) }
    }

    BubbleScaffold(
        hostInsets = hostInsets,
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        scrollBehindBarsWithIme = true,
        bottomBarScrim = false,
        topBar = {
            val title = when {
                debtId > 0 -> R.string.editdebtcollaps
                newJournal -> R.string.journal_new_card
                journalEntry -> R.string.journal_new_entry
                else -> R.string.newdebt
            }
            BubbleTopBar(stringResource(title), back, hostInsets, backEnabled = !busy && savedOwner == null) { diameter ->
                if (newPerson) {
                    BubbleActionsMenu(stringResource(R.string.debt_manage), diameter, enabled = !busy && savedOwner == null) { dismiss ->
                        // Keep the selected action stable as the form switches behind the closing menu.
                        val fromJournal = remember { newJournal }
                        val label = if (fromJournal) R.string.card_switch_to_debts else R.string.card_switch_to_journal
                        val icon = if (fromJournal) Icons.AutoMirrored.Outlined.ReceiptLong else Icons.AutoMirrored.Outlined.MenuBook
                        BubbleActionItem(stringResource(label), icon, onClick = {
                            dismiss()
                            createJournal = !createJournal
                        })
                    }
                } else {
                    Spacer(Modifier.size(diameter))
                }
            }
        },
        bottomAction = {
            if (failed) Text(stringResource(if (journalEntry) R.string.journal_create_failed else R.string.debt_save_failed),
                Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error)
            BubbleButton({
                showFieldErrors = true
                focus.clearFocus()
                when {
                    amountError != null -> scope.launch {
                        withFrameNanos {}
                        amountRequester.bringIntoView()
                    }
                    nameMissing -> scope.launch {
                        withFrameNanos {}
                        nameRequester.bringIntoView()
                    }
                    invalidDueDay || (!journalEntry && vm.hasPastReminder()) ->
                        scope.launch { scroll.animateScrollTo(scroll.maxValue) }
                    parsed != null -> {
                        feedback()
                        vm.saveDebt(ownerId, debtId, draftName, if (positive) parsed else -parsed,
                            entryDay, note.text.toString(), journalEntry = journalEntry)
                    }
                }
            }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("setFinanceButton"),
                enabled = !busy && !loadingPhoto && !precisionError && savedOwner == null &&
                    (selectedPersonId == null || selectedPerson != null),
                colors = directionColors.copy(
                    containerColor = saveFill,
                    contentColor = saveInk,
                    disabledContainerColor = directionColors.disabledContainerColor.compositeOver(colors.background),
                ),
            ) {
                Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
                Text(stringResource(if (journalEntry) R.string.journal_save_entry else R.string.debt_save),
                    Modifier.padding(start = 8.dp))
            }
        },
    ) { padding ->
        BubbleFormScroll(padding, Modifier.testTag("debtFormScroll"), scroll,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BubbleDirectionTabs(
                directions = listOf(true, false),
                selected = positive,
                indicatorColor = directionColors.containerColor,
                enabled = !busy && !vm.hasRepayments,
                onSelect = { positive = it },
                tabModifier = { Modifier.testTag(if (it) "directionPositive" else "directionNegative") },
            ) { direction, active ->
                val ink by animateColorAsState(
                    if (active) directionColors.contentColor else colors.ink, tween(200), label = "Debt tab color",
                )
                Row(
                    Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!journalEntry) {
                        Icon(if (direction) Icons.Outlined.SouthWest else Icons.Outlined.NorthEast,
                            null, Modifier.size(16.dp), tint = ink)
                    }
                    val label = if (journalEntry) {
                        if (direction) R.string.journal_plus else R.string.journal_minus
                    } else if (direction) R.string.show_positive else R.string.show_negative
                    Text(stringResource(label), color = ink, style = MaterialTheme.typography.titleSmall)
                }
            }
            if (vm.hasRepayments) {
                BubbleGroup(Modifier.bringIntoViewRequester(amountRequester)) {
                    BubbleValueRow(stringResource(R.string.sum), "${amount.text} $currency",
                    Modifier.testTag("lockedAmount")) }
            } else {
                val errorMessage = amountError?.takeIf { showFieldErrors && !precisionError }?.let { stringResource(it) }
                Column(Modifier.bringIntoViewRequester(amountRequester), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BubbleAmountField(
                        amount, currency, {}, Modifier.testTag("debtSumEditText"),
                        acceptEdits = !busy, errorMessage = errorMessage,
                        previous = previous?.abs(),
                        containerColor = amountContainer,
                        contentColor = amountInk,
                    ) {
                        if (!fromList || selectedPersonId != null) {
                            Text(currency, color = amountInk)
                        }
                        else BubbleOutlinedButton({
                            focus.clearFocus()
                            onCurrencyClick(currency)
                        }, enabled = !busy) {
                            Text(currency)
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.select_currency), Modifier.size(16.dp))
                        }
                    }
                    BubbleCurrencyWarning(if (precisionError) stringResource(R.string.currency_precision_amount, currency) else null)
                    if (errorMessage != null) Text(
                        errorMessage,
                        Modifier.padding(horizontal = 18.dp).testTag("debtAmountError")
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        color = colors.danger, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            BubbleGroup {
                CreateDebtPersonFields(vm, !fromList, name, selectedPerson, showFieldErrors && nameMissing, nameRequester)
                HorizontalDivider(color = colors.border)
                val noteHint = if (journalEntry) R.string.journal_optional_comment else R.string.debt_note_hint
                BubbleTextFieldRow(Icons.Outlined.Edit, stringResource(R.string.comment), note, stringResource(noteHint), !busy, null,
                    { true }, {}, Modifier.testTag("debtInfoEditText"))
                AnimatedVisibility(existingJournal, enter = inlineEnter(), exit = inlineExit) {
                    Column {
                        HorizontalDivider(color = colors.border)
                        BubbleDirectionTabs(
                            directions = listOf(true, false), selected = journalEntry, indicatorColor = colors.mint,
                            enabled = !busy,
                            onSelect = { entry -> journalDebtOwnerId = owner?.id?.takeUnless { entry } },
                            tabModifier = { Modifier.testTag(if (it) "journalOperationEntry" else "journalOperationDebt") },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        ) { entry, active ->
                            Text(
                                stringResource(if (entry) R.string.journal_operation_entry else R.string.journal_operation_debt),
                                Modifier.padding(8.dp), color = if (active) colors.onMint else colors.ink,
                            )
                        }
                    }
                }
                HorizontalDivider(color = colors.border)
                DebtEntryDate(vm, journalEntry)
            }
            AnimatedVisibility(!journalEntry, enter = inlineEnter(), exit = inlineExit) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BubbleSectionTitle(stringResource(R.string.debt_return_section))
                    BubbleGroup { DebtDueFields(vm) { scroll.animateScrollTo(scroll.maxValue) } }
                    if (invalidDueDay && showFieldErrors) {
                        Text(stringResource(R.string.debt_due_before_entry), color = colors.danger,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
            }
        }
    }
}
