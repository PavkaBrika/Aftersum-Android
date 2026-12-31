package com.breckneck.debtbook.finance.create

import com.breckneck.debtbook.common.MoneyRegion
import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.*
import com.breckneck.debtbook.finance.main.AnimatedPeriodLabel
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import kotlinx.coroutines.flow.first

private const val CategoryPickerStateKey = "categoryPicker"

@Composable
internal fun CreateFinanceScreen(
    vm: CreateFinanceViewModel,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    fromOnboarding: Boolean,
    confirmation: String?,
    formActive: Boolean,
    onSaveAnotherShown: () -> Unit,
    onSaveAnotherPressed: () -> Unit,
    onCurrencyClick: (String) -> Unit,
    onAddCategory: (FinanceCategoryState) -> Unit,
    onEditCategory: (FinanceCategory) -> Unit,
    categoryPickerVisible: Boolean,
    onCategoryPickerChange: (Boolean) -> Unit,
) {
    val colors = bubbleColors()
    val haptic = LocalHapticFeedback.current
    val direction by vm.direction.observeAsState(FinanceCategoryState.EXPENSE)
    val draftCurrency by vm.draftCurrency.observeAsState(vm.currency)
    val currency = if (vm.editing) vm.currency else draftCurrency
    val id by vm.categoryId.observeAsState(0)
    val categories by vm.categories.observeAsState(emptyList())
    val selected = categories.find { it.category.id == id }?.category
        ?.takeIf { !it.archived || id == vm.originalCategoryId }
    val saveState by vm.saveState.observeAsState()
    val changingCategory by vm.categoryChanging.observeAsState(false)
    val enabled = saveState != CreateFinanceViewModel.SaveState.SAVING && saveState != CreateFinanceViewModel.SaveState.SAVED && !changingCategory
    com.breckneck.debtbook.core.navigation.RouteBackHandler(enabled = !enabled) {}
    val failed by vm.loadFailed.observeAsState(false)
    val draft by vm.draftNumber.observeAsState(0)
    var attempted by rememberSaveable(draft) { mutableStateOf(false) }
    var revealInvalidField by remember { mutableIntStateOf(0) }
    val calendar = rememberSaveable { mutableStateOf(false) }
    val categoryPickerState = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val amount = key(draft, "amount") { rememberTextFieldState(vm.amount) }
    val comment = key(draft, "comment") { rememberTextFieldState(vm.comment) }
    var amountFocused by remember { mutableStateOf(false) }
    val amountFocus = remember { FocusRequester() }
    var focusedDraft by rememberSaveable { mutableIntStateOf(if (vm.fromReminder) -1 else 0) }
    val fieldAlpha = remember { Animatable(1f) }
    val expense = direction == FinanceCategoryState.EXPENSE
    val accentContainer = if (expense) colors.outgoingContainer else colors.mint
    val accentContent = if (expense) colors.outgoingOnPaper else colors.onMint
    val title = if (vm.editing) R.string.finance_edit_entry else if (expense)
        R.string.finance_new_expense else R.string.finance_new_income
    val heading = stringResource(title)
    val invalidAmount = amount.text.isEmpty() || vm.parsedAmount() == null
    val precisionError = vm.canChangeCurrency && invalidAmount && DecimalInput.exceedsPrecision(amount.text.toString(), currency, locale = MoneyRegion.locale)
    val missingCategory = selected == null && id != vm.originalCategoryId
    val amountError = if (attempted && invalidAmount && !precisionError) stringResource(R.string.repayment_invalid) else null
    val categoryError = attempted && missingCategory
    val amountRequester = remember { BringIntoViewRequester() }
    val categoryRequester = remember { BringIntoViewRequester() }

    val window = LocalWindowInfo.current
    LaunchedEffect(draft) {
        if (draft != focusedDraft) {
            snapshotFlow { window.isWindowFocused }.first { it }
            focusedDraft = draft
            amountFocus.requestFocus()
            keyboard?.show()
            if (draft == 0) return@LaunchedEffect
            fieldAlpha.snapTo(.5f)
            amountRequester.bringIntoView()
            fieldAlpha.animateTo(1f, tween(180))
        }
    }

    LaunchedEffect(revealInvalidField) {
        if (revealInvalidField > 0) {
            if (invalidAmount) amountRequester.bringIntoView()
            else if (missingCategory) categoryRequester.bringIntoView()
        }
    }

    val density = LocalDensity.current
    val keyboardHeight = WindowInsets.ime.getBottom(density)
    val windowHeight = LocalWindowInfo.current.containerSize.height
    // In a short landscape viewport, let the bars scroll so the focused field has room above the IME.
    val scrollBars = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE &&
        keyboardHeight > 0 && with(density) { (windowHeight - keyboardHeight).toDp() < 240.dp }
    var reportedSaveAnother by rememberSaveable { mutableStateOf(false) }
    val canSave = enabled && !precisionError
    fun submit(addAnother: Boolean) {
        if (!canSave || !vm.canSubmit) return
        if (addAnother) onSaveAnotherPressed()
        attempted = true
        if (invalidAmount || missingCategory) {
            revealInvalidField++
        } else {
            if (!addAnother) focus.clearFocus()
            vm.save(addAnother)
        }
    }

    val saveAction: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(horizontal = if (scrollBars) 0.dp else 16.dp)) {
            if (saveState == CreateFinanceViewModel.SaveState.ERROR) {
                Text(
                    stringResource(R.string.save_failed_retry),
                    Modifier.background(colors.background).padding(vertical = 4.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.danger,
                )
            }
            BubbleButton(
                { submit(false) },
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                enabled = canSave,
            ) {
                Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
                val label = if (fromOnboarding) financeRecordLabel(direction) else R.string.finance_save_entry
                Text(stringResource(label), Modifier.padding(start = 8.dp))
            }
            if (!vm.editing && !fromOnboarding) {
                var visible by remember { mutableStateOf(false) }
                val available = formActive && !calendar.value && canSave && visible
                LaunchedEffect(available) {
                    if (available && !reportedSaveAnother) {
                        reportedSaveAnother = true
                        onSaveAnotherShown()
                    }
                }
                BubbleOutlinedButton(
                    onClick = { submit(true) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).onGloballyPositioned {
                        visible = !it.boundsInWindow().isEmpty
                    },
                    enabled = canSave,
                ) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.finance_save_another), Modifier.padding(start = 8.dp))
                }
            }
        }
    }
    BubbleScaffold(
        hostInsets = hostInsets,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = if (scrollBars) 0.dp else 16.dp),
        scrollBehindBarsWithIme = true,
        statusBarScrim = false,
        bottomBarScrim = false,
        topBar = if (scrollBars) null else {
            { BubbleTopBar(heading, onBack, hostInsets, backEnabled = enabled, confirmation = confirmation) }
        },
        bottomAction = if (scrollBars) null else saveAction,
    ) { padding ->
        BubbleFormScroll(padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (scrollBars) {
                BubbleTopBar(heading, onBack, PaddingValues(0.dp), backEnabled = enabled, confirmation = confirmation)
            }
            if (!vm.editing) {
                FinanceDirection(direction, enabled = enabled, select = vm::changeDirection)
            }

            Column(
                Modifier.bringIntoViewRequester(amountRequester),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BubbleAmountField(
                    amount,
                    currency,
                    vm::changeAmount,
                    modifier = Modifier.focusRequester(amountFocus).onFocusChanged { amountFocused = it.isFocused }
                        .graphicsLayer { alpha = fieldAlpha.value },
                    acceptEdits = enabled,
                    previous = vm.originalAmount,
                    errorMessage = amountError,
                    containerColor = accentContainer,
                    contentColor = accentContent,
                ) {
                    if (vm.canChangeCurrency) {
                        BubbleOutlinedButton(
                            onClick = {
                                focus.clearFocus()
                                keyboard?.hide()
                                onCurrencyClick(currency)
                            },
                            enabled = enabled,
                        ) {
                            Text(currency)
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                stringResource(R.string.select_currency),
                                Modifier.size(16.dp),
                            )
                        }
                    } else {
                        Text(currency, color = accentContent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
                BubbleCurrencyWarning(if (precisionError) stringResource(R.string.currency_precision_amount, currency) else null)
                if (amountError != null) Text(amountError, Modifier.padding(horizontal = 12.dp), color = colors.danger)
                if (expense && id > 0) key(draft) {
                    ExpenseLimitNotice(
                        vm, id, currency, vm.parsedAmount(),
                        editingAmount = amountFocused && keyboardHeight > 0 && !scrollBars,
                    )
                }
            }

            FinanceCategoryField(
                selected,
                enabled,
                categoryError,
                Modifier.bringIntoViewRequester(categoryRequester).graphicsLayer { alpha = fieldAlpha.value },
            ) {
                focus.clearFocus()
                keyboard?.hide()
                categoryPickerState.removeState(CategoryPickerStateKey)
                onCategoryPickerChange(true)
            }

            FinanceEntryDetails(
                vm, comment, enabled, calendarState = calendar,
                commentModifier = Modifier.graphicsLayer { alpha = fieldAlpha.value },
            )
            if (failed) BubbleOutlinedButton(vm::reload) { Text(stringResource(R.string.history_retry)) }
            if (scrollBars) saveAction()
        }
    }
    if (categoryPickerVisible) {
        categoryPickerState.SaveableStateProvider(CategoryPickerStateKey) {
            FinanceCategoryPicker(
                vm = vm,
                options = categories,
                selectedId = id,
                onDismiss = { onCategoryPickerChange(false) },
                onSelect = { category ->
                    if (id != category.id) {
                        vm.categoryId.value = category.id
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                },
                onAdd = { onAddCategory(direction) },
                onEdit = onEditCategory,
            )
        }
    }
}

@Composable
internal fun FinanceEntryDetails(
    vm: CreateFinanceViewModel,
    comment: TextFieldState,
    enabled: Boolean,
    tracking: FinanceTracking? = null,
    calendarState: MutableState<Boolean> = rememberSaveable { mutableStateOf(false) },
    commentModifier: Modifier = Modifier,
) {
    val day by vm.day.observeAsState(requireNotNull(vm.day.value))
    var calendar by calendarState
    val focus = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    BubbleGroup {
        FinanceEntryDate(
            day = day,
            enabled = enabled,
            tracking = tracking,
            onStep = { step ->
                tracking?.pressed(if (step < 0) EntryAction.PREVIOUS_DAY else EntryAction.NEXT_DAY)
                val current = FinancePeriod(FinanceInterval.DAY, requireNotNull(vm.day.value))
                vm.day.value = current.shifted(step).day
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            },
            onSelect = {
                tracking?.pressed(EntryAction.PICK_DATE)
                focus.clearFocus()
                calendar = true
            },
        )
        HorizontalDivider()
        BubbleTextFieldRow(Icons.Outlined.Edit, stringResource(R.string.comment), comment,
            stringResource(R.string.due_optional), enabled, null, { true }, vm::changeComment,
            modifier = commentModifier, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
    }
    if (calendar) FinanceDatePicker(day, onSelect = { vm.day.value = it; calendar = false }, onDismiss = { calendar = false })
}

@Composable
private fun FinanceCategoryField(
    selected: FinanceCategory?,
    enabled: Boolean,
    showError: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = bubbleColors()
    val prompt = stringResource(R.string.you_must_select_category)
    val errorMessage = if (showError) stringResource(R.string.finance_category_not_selected) else null
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BubbleGroup {
            BubbleFieldRow(
                Icons.Outlined.Category,
                stringResource(R.string.category),
                Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                    .semantics {
                        if (errorMessage != null) {
                            error(errorMessage)
                            liveRegion = LiveRegionMode.Polite
                        }
                    },
                leading = if (selected == null) null else {
                    { CategoryBadge(selected, Modifier.size(32.dp).clearAndSetSemantics {}) }
                },
                trailing = {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = colors.muted)
                },
            ) {
                Text(
                    selected?.localizedName() ?: prompt,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (selected == null) colors.muted else colors.ink,
                )
            }
        }
        if (errorMessage != null) {
            Text(
                errorMessage,
                Modifier.padding(horizontal = 12.dp),
                color = colors.danger,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinanceEntryDate(
    day: String,
    enabled: Boolean,
    tracking: FinanceTracking?,
    onStep: (Int) -> Unit,
    onSelect: () -> Unit,
) {
    val years = DatePickerDefaults.YearRange
    val previous = enabled && day > "${years.first}-01-01"
    val next = enabled && day < "${years.last}-12-31"
    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BubbleFieldRow(
            Icons.Outlined.DateRange,
            stringResource(R.string.finance_entry_date),
            Modifier.weight(1f).then(tracking?.visible(EntryAction.PICK_DATE, enabled) ?: Modifier)
                .clickable(enabled = enabled, role = Role.Button, onClick = onSelect),
        ) {
            AnimatedPeriodLabel(FinancePeriod(FinanceInterval.DAY, day), Alignment.CenterStart) { Text(it) }
        }
        BubbleIconButton(diameter = 40.dp, onClick = { onStep(-1) }, enabled = previous,
            modifier = tracking?.visible(EntryAction.PREVIOUS_DAY, previous) ?: Modifier) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.finance_previous_day))
        }
        BubbleIconButton(diameter = 40.dp, onClick = { onStep(1) }, enabled = next,
            modifier = tracking?.visible(EntryAction.NEXT_DAY, next) ?: Modifier) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.finance_next_day))
        }
    }
}
