package com.breckneck.debtbook.goal.create.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.CallReceived
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import com.breckneck.debtbook.core.ui.components.BubbleAmountField
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleFieldRow
import com.breckneck.debtbook.core.ui.components.BubbleFormScroll
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleNoticeCard
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.ui.components.inlineEnter
import com.breckneck.debtbook.core.ui.components.inlineExit
import com.breckneck.debtbook.core.ui.components.BubblePhotoPickerRow
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleTextFieldRow
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.components.currencyLabel
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.goal.create.CreateGoalsAction
import com.breckneck.debtbook.goal.create.CreateGoalsFormValidation
import com.breckneck.debtbook.goal.create.CreateGoalsState
import com.breckneck.debtbook.goal.create.CreateGoalsViewModel
import com.breckneck.debtbook.goal.create.model.CreateGoalUi
import com.breckneck.debtbook.goal.create.model.SavedSumError
import com.breckneck.debtbook.goal.create.model.SumError
import com.breckneck.debtbook.goal.ui.GoalCoverPhoto
import com.breckneck.debtbook.goal.ui.GoalDatePickerDialog
import com.breckneck.debtbook.goal.ui.goalListCardContentPadding
import com.breckneck.debtbook.reminders.*
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.LedgerDate
import java.util.concurrent.TimeUnit
import org.orbitmvi.orbit.compose.collectAsState

@Composable
internal fun CreateGoalsScreen(vm: CreateGoalsViewModel, hostInsets: PaddingValues, onCurrencyClick: (String) -> Unit) {
    val state by vm.collectAsState()
    CreateGoalsContent(state, vm::onAction, hostInsets, onCurrencyClick, vm.deadlineChoice) { vm.deadlineChoice = it }
}

@Composable
internal fun CreateGoalsContent(
    state: CreateGoalsState,
    onAction: (CreateGoalsAction) -> Unit,
    hostInsets: PaddingValues = PaddingValues(0.dp),
    onCurrencyClick: (String) -> Unit = {},
    initialChoice: Int = 0,
    onChoice: (Int) -> Unit = {},
) {
    val colors = bubbleColors()
    val goal = state.goal
    val enabled = state.isInitialized && !state.isSaving
    val title = stringResource(if (state.isEditMode) R.string.goal_edit else R.string.goal_new)
    val scroll = rememberScrollState()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun openDatePicker() {
        focus.clearFocus()
        keyboard?.hide()
        onAction(CreateGoalsAction.DateClick)
    }
    val hasInputError = state.nameError != null || state.sumError != null || state.savedSumError != null
    LaunchedEffect(hasInputError) {
        if (hasInputError) scroll.animateScrollTo(0)
    }
    RouteBackHandler(enabled = state.isSaving) {}
    BubbleScaffold(
        hostInsets = hostInsets,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        topBar = {
            BubbleTopBar(
                title = title,
                onBack = { onAction(CreateGoalsAction.BackClick) },
                hostInsets = hostInsets,
                backEnabled = !state.isSaving,
            )
        },
        bottomAction = {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                if (state.saveFailed || state.photoFailed) {
                    Text(
                        stringResource(if (state.photoFailed) R.string.goal_photo_error else R.string.save_failed_retry),
                        Modifier.padding(bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = colors.danger,
                    )
                }
                BubbleButton(
                    onClick = {
                        focus.clearFocus()
                        keyboard?.hide()
                        onAction(CreateGoalsAction.SaveClick)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled && !state.hasPrecisionError,
                ) {
                    if (state.isSaving) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
                        Text(
                            stringResource(if (state.isEditMode) R.string.goal_save else R.string.goal_create),
                            Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        },
    ) { padding ->
        if (!state.isInitialized) return@BubbleScaffold
        BubbleFormScroll(padding, scroll = scroll, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val warning = when (state.sumError) {
                SumError.TARGET_PRECISION -> stringResource(R.string.goal_target_precision, goal.currency)
                SumError.SAVINGS_PRECISION -> stringResource(R.string.goal_currency_precision, goal.currency)
                else -> null
            }
            val amountError = when {
                state.sumError == null || warning != null -> null
                state.sumError == SumError.BELOW_SAVINGS -> stringResource(R.string.goal_target_above_savings)
                else -> stringResource(R.string.goal_amount_invalid)
            }
            val currencyDescription = stringResource(R.string.a11y_currency_picker, currencyLabel(goal.currency))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BubbleAmountField(
                    state = rememberTextFieldState(initialText = goal.sum),
                    currency = goal.currency,
                    onValueChange = { onAction(CreateGoalsAction.SumChanged(it)) },
                    acceptEdits = enabled,
                    errorMessage = amountError,
                    label = stringResource(R.string.goal_target_amount),
                    imeAction = ImeAction.Next,
                ) {
                    BubbleOutlinedButton(
                        onClick = {
                            focus.clearFocus()
                            keyboard?.hide()
                            onCurrencyClick(goal.currency)
                        },
                        modifier = Modifier.semantics { contentDescription = currencyDescription },
                        enabled = enabled,
                    ) {
                        Text(goal.currency)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp))
                    }
                }
                AnimatedContent(
                    targetState = warning,
                    transitionSpec = { (inlineEnter() togetherWith inlineExit).using(null) },
                    label = "Goal currency warning",
                ) { message ->
                    if (message != null) {
                        BubbleNoticeCard(
                            title = stringResource(R.string.goal_currency_warning),
                            description = message,
                            containerColor = colors.dangerContainer,
                            contentColor = colors.danger,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                if (amountError != null) {
                    Text(
                        amountError,
                        Modifier.padding(horizontal = 18.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = colors.danger,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            BubbleGroup {
                BubbleTextFieldRow(
                    icon = Icons.Outlined.Flag,
                    label = stringResource(R.string.name),
                    state = rememberTextFieldState(initialText = goal.name),
                    placeholder = stringResource(R.string.goal_name_hint),
                    enabled = enabled,
                    errorMessage = state.nameError?.let { stringResource(R.string.youmustentername) },
                    accepts = { it.length <= CreateGoalsFormValidation.MAX_NAME_LENGTH },
                    onChange = { onAction(CreateGoalsAction.NameChanged(it)) },
                )
                if (!state.isEditMode) {
                    HorizontalDivider(color = colors.border)
                    BubbleTextFieldRow(
                        icon = Icons.AutoMirrored.Outlined.CallReceived,
                        label = stringResource(R.string.already_saved_sum),
                        state = rememberTextFieldState(initialText = goal.savedSum),
                        placeholder = "0",
                        enabled = enabled,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        errorMessage = when (state.savedSumError) {
                            SavedSumError.GREATER_THAN_SUM -> stringResource(R.string.goal_invalid_saved_amount)
                            SavedSumError.INVALID, SavedSumError.NEGATIVE -> stringResource(R.string.goal_amount_invalid)
                            null -> null
                        },
                        accepts = { DecimalInput.isEditable(it, goal.currency) },
                        onChange = { onAction(CreateGoalsAction.SavedSumChanged(it)) },
                    )
                }
                HorizontalDivider(color = colors.border)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BubbleFieldRow(
                        Icons.Outlined.CalendarMonth, stringResource(R.string.goal_date_optional),
                        Modifier.weight(1f).clickable(enabled = enabled, role = Role.Button) { openDatePicker() },
                    ) {
                        Text(goal.goalDate?.let { regionalDate(it) } ?: stringResource(R.string.goal_choose_date),
                            color = if (goal.goalDate == null) colors.muted else colors.ink)
                    }
                    if (goal.goalDate != null) {
                        IconButton(onClick = { onAction(CreateGoalsAction.ClearDate) }, enabled = enabled) {
                            Icon(Icons.Outlined.Close, stringResource(R.string.goal_clear_date))
                        }
                    }
                }
                var choice by rememberSaveable { mutableIntStateOf(initialChoice) }
                DeadlineFormOffer(ReminderSection.GOALS, goal.goalDate != null && !state.dateInvalid, choice, enabled) {
                    choice = it
                    onChoice(it)
                }
                if (state.dateInvalid) Text(stringResource(R.string.goal_date_future), Modifier.padding(12.dp), color = colors.danger)
            }
            val photo = goal.imagePath ?: goal.imageUri
            val photoTransition = updateTransition(photo, label = "Goal cover")
            val photoRequester = remember { BringIntoViewRequester() }
            val previewReady = photoTransition.currentState == photo && !photoTransition.isRunning
            LaunchedEffect(goal.imageUri, previewReady) {
                if (goal.imageUri != null && previewReady) photoRequester.bringIntoView()
            }
            BubbleGroup(Modifier.bringIntoViewRequester(photoRequester)) {
                photoTransition.AnimatedContent(
                    transitionSpec = {
                        (fadeIn(tween(180)) togetherWith fadeOut(tween(150)))
                            .using(SizeTransform { _, _ -> tween(220) })
                    },
                    contentAlignment = Alignment.TopCenter,
                    contentKey = { it != null },
                ) { cover ->
                    if (cover == null) {
                        // Keep the width fixed so SizeTransform only animates the height.
                        Spacer(Modifier.fillMaxWidth())
                    } else {
                        GoalCoverPhoto(
                            cover,
                            Modifier.padding(
                                start = goalListCardContentPadding,
                                top = goalListCardContentPadding,
                                end = goalListCardContentPadding,
                            ),
                        )
                    }
                }
                BubblePhotoPickerRow(
                    label = stringResource(if (photo == null) R.string.goal_photo_choose else R.string.goal_photo_replace),
                    removeLabel = stringResource(R.string.goal_photo_remove),
                    onPick = {
                        keyboard?.hide()
                        onAction(CreateGoalsAction.PhotoCardClick)
                    },
                    enabled = enabled,
                    onRemove = photo?.let { { onAction(CreateGoalsAction.DeleteImage) } },
                )
            }
        }
    }
    if (state.isDatePickerVisible) {
        GoalDatePickerDialog(
            selectedDay = goal.goalDate?.let(LedgerDate::fromDate),
            firstSelectableMillis = LedgerDate.pickerMillis(LedgerDate.today()) + TimeUnit.DAYS.toMillis(1),
            onSelect = { day ->
                keyboard?.hide()
                onAction(CreateGoalsAction.DateSelected(LedgerDate.fromPickerMillis(LedgerDate.pickerMillis(day))))
            },
            onDismiss = { onAction(CreateGoalsAction.DismissDatePicker) },
        )
    }
}

@PreviewLightDark
@Composable
private fun CreateGoalsPreview() {
    DebtBookTheme {
        CreateGoalsContent(
            CreateGoalsState.initial().copy(
                goal = CreateGoalUi(currency = "RUB"),
                isInitialized = true,
            ),
            onAction = {},
        )
    }
}
