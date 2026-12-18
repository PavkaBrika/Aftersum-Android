package com.breckneck.debtbook.core.navigation

import com.breckneck.debtbook.reminders.*
import android.os.Build
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.toRoute
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.auth.SystemPicker
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.core.rememberSystemPhotoPicker
import com.breckneck.debtbook.goal.create.CreateGoalsAction
import com.breckneck.debtbook.goal.create.CreateGoalsSideEffect
import com.breckneck.debtbook.goal.create.CreateGoalsViewModel
import com.breckneck.debtbook.goal.create.screen.CreateGoalsScreen
import com.breckneck.debtbook.goal.details.GoalDetailsEffect
import com.breckneck.debtbook.goal.details.GoalDetailsScreen
import com.breckneck.debtbook.goal.details.GoalDetailsViewModel
import com.breckneck.debtbook.goal.main.GoalsSideEffect
import com.breckneck.debtbook.goal.main.GoalsViewModel
import com.breckneck.debtbook.goal.main.screen.GoalsScreen
import com.breckneck.debtbook.goal.split.GoalSplitScreen
import com.breckneck.debtbook.goal.split.GoalSplitViewModel
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.orbitmvi.orbit.compose.collectAsState

internal fun NavGraphBuilder.goalDestinations(
    nav: NavHostController,
    insets: @Composable () -> PaddingValues,
    activity: MainActivity,
) {
    destination<Goals>(nav) {
        val vm = hiltViewModel<GoalsViewModel>(entry)
        val view = LocalView.current
        RefreshOnStart(vm::onStart)
        WhileResumed {
            vm.container.sideEffectFlow.collect { effect ->
                when (effect) {
                    GoalsSideEffect.DepositSaved -> activity.onRecordSaved(entry) {
                        vm.container.stateFlow.first { it.adjustment == null }
                    }
                    GoalsSideEffect.GoalReached ->
                        ViewCompat.performHapticFeedback(view, HapticFeedbackConstantsCompat.CONFIRM)
                }
            }
        }
        GoalsScreen(
            vm, insets(),
            claimAddTip = { activity.canAccessApp() && activity.onboarding.claimAddTip(FirstEntrySection.GOALS) },
            onAdd = { openFromUser(GoalForm(), activity) },
            onSplit = { openFromUser(SplitContribution, activity) },
            onOpen = { openFromUser(GoalDetails(it), activity) },
        )
    }

    destination<SplitContribution>(nav) {
        val vm = hiltViewModel<GoalSplitViewModel>(entry)
        WhileResumed { vm.observe() }
        GoalSplitScreen(vm, insets(), ::back) { openFromUser(GoalDetails(it), activity) }
    }

    destination<ReminderGoals>(nav) {
        val route = entry.toRoute<ReminderGoals>()
        val ui by activity.habitReminders.ui.collectAsStateWithLifecycle()
        ReminderPage(R.string.goal_group, insets(), ::back) {
            if (route.book == ui.state.book) route.ids.split(",").mapNotNull(String::toIntOrNull).forEach { id ->
                ui.goalNames[id]?.let { name ->
                    com.breckneck.debtbook.settings.SettingsRow(name) { openFromUser(GoalDetails(id), activity) }
                }
            }
        }
    }

    destination<GoalDetails>(nav) {
        val vm = hiltViewModel<GoalDetailsViewModel>(entry)
        val view = LocalView.current
        val context = LocalContext.current
        Result<Boolean>(GOAL_EDIT_RESULT) { vm.retryHistory() }
        WhileResumed {
            vm.container.sideEffectFlow.collect { effect ->
                when (effect) {
                    GoalDetailsEffect.WithdrawalRejected ->
                        ViewCompat.performHapticFeedback(view, HapticFeedbackConstantsCompat.REJECT)
                    is GoalDetailsEffect.BalanceChanged -> {
                        activity.onRecordSaved(entry) {
                            vm.container.stateFlow.first { it.adjustment == null }
                        }
                        if (effect.goal.savedSum >= effect.goal.sum) {
                            ViewCompat.performHapticFeedback(view, HapticFeedbackConstantsCompat.CONFIRM)
                        }
                    }
                    GoalDetailsEffect.Deleted, GoalDetailsEffect.ArchiveChanged -> back()
                    GoalDetailsEffect.Missing -> {
                        Toast.makeText(context, R.string.error, Toast.LENGTH_SHORT).show()
                        back()
                    }
                }
            }
        }
        val route = entry.toRoute<GoalDetails>()
        var configuringReminder by rememberSaveable { mutableStateOf(false) }
        GoalDetailsScreen(vm, insets(), ::back,
            reminder = {
                GoalReminderRow(activity, route.goalId) { configuringReminder = true }
            },
        ) { openFromUser(GoalForm(route.goalId), activity) }
        if (configuringReminder && LocalRouteActive.current && activity.canAccessApp()) {
            GoalReminderSheet(activity, route.goalId) { configuringReminder = false }
        }
    }

    destination<GoalForm>(nav) {
        val route = entry.toRoute<GoalForm>()
        val vm = hiltViewModel<CreateGoalsViewModel, CreateGoalsViewModel.Factory>(entry) {
            it.create(route, entrySource)
        }
        val state by vm.collectAsState()
        val context = LocalContext.current
        val view = LocalView.current
        val focus = LocalFocusManager.current
        val ime = WindowInsets.ime
        val density = LocalDensity.current
        val contract = remember { ActivityResultContracts.OpenDocument() }
        val pickPhoto = rememberSystemPhotoPicker(SystemPicker.GOAL_PHOTO, contract,
            onFailure = { Toast.makeText(context, R.string.goal_photo_error, Toast.LENGTH_SHORT).show() },
        ) { uri -> vm.onAction(CreateGoalsAction.ImagePicked(uri)) }
        Result<String>(CURRENCY_RESULT) { vm.onAction(CreateGoalsAction.CurrencySelected(it)) }
        WhileResumed {
            // Before Android 11, opening Edit during keyboard dismissal can leave the
            // previous form's IME height in Compose even after the window is clear.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && ime.getBottom(density) > 0 &&
                ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == false
            ) {
                view.requestApplyInsets()
            }
            vm.container.sideEffectFlow.collectLatest { effect ->
                when (effect) {
                    CreateGoalsSideEffect.NavigateBack -> back()
                    CreateGoalsSideEffect.Updated -> {
                        if (vm.container.stateFlow.value.goal.goalDate != null) activity.commitDeadline(ReminderSection.GOALS, vm.deadlineChoice)
                        activity.onRecordSaved(entry)
                        if (nav.previousBackStackEntry?.destination?.hasRoute<GoalDetails>() == true) {
                            returnResult(GOAL_EDIT_RESULT, true)
                        } else back()
                    }
                    is CreateGoalsSideEffect.Created -> if (isCurrent) {
                        activity.habitReminders.goalCreated(effect.goalId)
                        if (vm.container.stateFlow.value.goal.goalDate != null) activity.commitDeadline(ReminderSection.GOALS, vm.deadlineChoice)
                        activity.onboarding.recordCreated(FirstEntrySection.GOALS)
                        if (isFromOnboarding) {
                            nav.finishOnboarding(MainTab.GOALS)
                            nav.navigate(GoalDetails(effect.goalId))
                            activity.onRecordSaved(entry)
                        } else {
                            activity.onRecordSaved(entry)
                            open(GoalDetails(effect.goalId)) { popUpTo<GoalForm> { inclusive = true } }
                        }
                    }
                    CreateGoalsSideEffect.MissingGoal -> {
                        Toast.makeText(context, R.string.error, Toast.LENGTH_SHORT).show()
                        back()
                    }
                    CreateGoalsSideEffect.LaunchImagePicker -> {
                        // Keep the field focused until the keyboard closes and both the window
                        // and Compose have stopped reserving space for it.
                        val imeType = WindowInsetsCompat.Type.ime()
                        withTimeoutOrNull(1_000) {
                            while (ime.getBottom(density) > 0 ||
                                ViewCompat.getRootWindowInsets(view)?.isVisible(imeType) == true
                            ) {
                                awaitFrame()
                            }
                        }
                        if (isCurrent) {
                            focus.clearFocus()
                            pickPhoto(arrayOf("image/*"))
                        }
                    }
                }
            }
        }
        if (state.isInitialized || state.isSaving) {
            CreateGoalsScreen(vm, insets()) {
                openFromUser(Currencies(it, editingGoal = state.isEditMode), activity)
            }
        } else {
            RouteLoadingScreen(insets(), if (route.goalId > 0) R.string.goal_edit else R.string.goal_new,
                ::back, state.loadFailed, vm::retry)
        }
    }
}
