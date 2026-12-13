package com.breckneck.debtbook.reminders

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.reminders.formatMinute

@Composable
internal fun FinanceReminderOffer(activity: MainActivity, ready: Boolean, visit: String, bottomInset: Dp, onConfigure: () -> Unit) {
    val reminders = activity.habitReminders
    val ui by reminders.ui.collectAsStateWithLifecycle()
    if (!ready || !LocalRouteActive.current || !activity.canAccessApp()) return
    val show = ui.state.showFinanceOfferCard(visit)
    val visibility = remember(visit) { MutableTransitionState(show && ui.state.lastVisitShown == visit) }
    visibility.targetState = show
    val requester = remember { BringIntoViewRequester() }
    val inset = with(LocalDensity.current) { bottomInset.toPx() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    LaunchedEffect(visibility.isIdle, show, bounds) {
        val card = bounds ?: return@LaunchedEffect
        if (show && visibility.isIdle && ui.state.lastVisitShown != visit) {
            reminders.shown(visit)
            // Keep the trailing action above the floating add button on short screens.
            requester.bringIntoView(card.copy(bottom = card.bottom + inset))
        }
    }
    AnimatedVisibility(visibility, enter = inlineEnter(delayMillis = 260), exit = inlineExit) {
        BubbleHint(
            icon = Icons.Outlined.NotificationsNone,
            title = R.string.reminder_finance_offer_title,
            description = R.string.reminder_finance_offer_detail,
            dismissLabel = R.string.reminder_dismiss,
            action = R.string.reminder_configure,
            onDismiss = reminders::dismissFinanceOfferCard,
            onAction = {
                reminderAnalytics.event(ReminderEvent.CONFIGURE, Scenario.FINANCE, Origin.CARD)
                onConfigure()
            },
            modifier = Modifier.padding(top = 10.dp).testTag("financeReminderOfferCard")
                .bringIntoViewRequester(requester).onGloballyPositioned {
                    bounds = if (it.boundsInWindow().isEmpty) null
                        else Rect(0f, 0f, it.size.width.toFloat(), it.size.height.toFloat())
                },
            enabled = show,
        )
    }
}

@Composable
internal fun GoalReminderRow(activity: MainActivity, id: Int, configure: () -> Unit) {
    val reminders = activity.habitReminders
    val ui by reminders.ui.collectAsStateWithLifecycle()
    val rule = ui.state.goalRule(id)
    var seenHere by rememberSaveable(id) { mutableStateOf(false) }
    val active = LocalRouteActive.current
    LaunchedEffect(active) { if (!active) seenHere = false }
    val offer = rule == null && (seenHere || id in ui.state.newGoals)
    AnimatedContent(offer, label = "Goal reminder suggestion") { show ->
        if (show) {
            ScheduleOffer(
                title = stringResource(R.string.top_up_offer_title),
                detail = stringResource(R.string.top_up_offer_detail),
                modifier = Modifier.testTag("goalReminderOffer").onGloballyPositioned {
                    if (active && !seenHere && id in ui.state.newGoals && !it.boundsInWindow().isEmpty) {
                        seenHere = true
                        reminderAnalytics.event(ReminderEvent.SHOWN, Scenario.TOP_UP, Origin.CARD)
                        reminders.goalSeen(id)
                    }
                },
                dismiss = {
                    seenHere = false
                    reminderAnalytics.event(ReminderEvent.CLOSED, Scenario.TOP_UP, Origin.CARD)
                },
                configure = {
                    reminderAnalytics.event(ReminderEvent.CONFIGURE, Scenario.TOP_UP, Origin.CARD)
                    configure()
                },
            )
        } else {
            ScheduleRow(stringResource(R.string.reminder_goal), rule, configure)
        }
    }
}

@Composable
private fun ScheduleOffer(
    title: String,
    detail: String,
    dismiss: () -> Unit,
    configure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = bubbleColors()
    Column(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ReminderIcon()
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(title, Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            BubbleIconButton(dismiss, diameter = 32.dp, containerColor = colors.fill) {
                Icon(Icons.Outlined.Close, stringResource(R.string.reminder_dismiss), Modifier.size(18.dp))
            }
        }
        Text(detail, Modifier.padding(bottom = 12.dp),
            style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        BubbleButton(configure, Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.reminder_configure))
        }
    }
}

// Stable values shared by the saved drafts of both forms.
internal object DeadlineChoice {
    const val UNSEEN = 0
    const val OFFERED = 1
    const val ENABLE = 2
    const val DECLINE = 3
}

@Composable
private fun ReminderIcon(choice: Int = DeadlineChoice.UNSEEN) {
    val colors = bubbleColors()
    Box(Modifier.size(34.dp).background(if (choice == DeadlineChoice.DECLINE) colors.fill else colors.mint, CircleShape),
        contentAlignment = Alignment.Center) {
        Icon(when (choice) {
            DeadlineChoice.ENABLE -> Icons.Outlined.Check
            DeadlineChoice.DECLINE -> Icons.Outlined.NotificationsOff
            else -> Icons.Outlined.NotificationsNone
        }, null, Modifier.size(20.dp), tint = if (choice == DeadlineChoice.DECLINE) colors.muted else colors.onMint)
    }
}

@Composable
internal fun DeadlineFormOffer(
    section: ReminderSection,
    visible: Boolean,
    choice: Int,
    enabled: Boolean,
    revealFormEnd: (suspend () -> Unit)? = null,
    change: (Int) -> Unit,
) {
    val visibility = remember { MutableTransitionState(visible) }
    val requester = remember { BringIntoViewRequester() }
    var reveal by remember { mutableStateOf(!visible) }
    visibility.targetState = visible
    // Reveal the new actions above the fixed save button, without scrolling on form restore.
    LaunchedEffect(visible, visibility.isIdle) {
        if (!visible) reveal = true
        else if (reveal && visibility.isIdle && visibility.currentState) {
            withFrameNanos {}
            if (revealFormEnd != null) revealFormEnd() else requester.bringIntoView()
            reveal = false
        }
    }
    AnimatedVisibility(visibleState = visibility, enter = inlineEnter(), exit = inlineExit, modifier = Modifier.bringIntoViewRequester(requester)) {
        DeadlineOffer(section, choice, enabled, change)
    }
}

@Composable
internal fun DeadlineOffer(section: ReminderSection, choice: Int, enabled: Boolean, change: (Int) -> Unit) {
    val reminders = HabitReminders.get(LocalContext.current)
    val ui by reminders.ui.collectAsStateWithLifecycle()
    if (section.name in ui.state.dueAsked) return
    val goal = section == ReminderSection.GOALS
    val scenario = if (goal) Scenario.GOAL_DUE else Scenario.DEBT_DUE
    val colors = bubbleColors()
    Column(Modifier.fillMaxWidth().testTag("deadlineOffer").onGloballyPositioned {
        if (!it.boundsInWindow().isEmpty && choice == DeadlineChoice.UNSEEN) {
            reminderAnalytics.event(ReminderEvent.SHOWN, scenario, Origin.FORM)
            change(DeadlineChoice.OFFERED)
        }
    }) {
        HorizontalDivider(color = colors.border)
        AnimatedContent(choice.coerceAtLeast(DeadlineChoice.OFFERED), label = "Deadline choice") { answer ->
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReminderIcon(answer)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(if (goal) R.string.all_goal_deadlines else R.string.all_debt_deadlines),
                            Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold)
                        if (answer != DeadlineChoice.OFFERED) {
                            Text(stringResource(if (answer == DeadlineChoice.ENABLE) R.string.reminder_after_save else R.string.reminder_off),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (answer == DeadlineChoice.ENABLE) colors.action else colors.muted)
                        }
                    }
                    if (answer != DeadlineChoice.OFFERED) TextButton({ change(DeadlineChoice.OFFERED) }, enabled = enabled) {
                        Text(stringResource(R.string.edit), color = colors.action)
                    }
                }
                if (answer == DeadlineChoice.OFFERED) {
                    Text(
                        if (goal) stringResource(R.string.goal_due_offer)
                        else stringResource(R.string.debt_due_offer, formatMinute(ui.state.debtMinute)),
                        Modifier.padding(top = 8.dp, bottom = 12.dp),
                        style = MaterialTheme.typography.bodyMedium, color = colors.muted,
                    )
                    val decline = {
                        reminderAnalytics.event(ReminderEvent.CLOSED, scenario, Origin.FORM)
                        change(DeadlineChoice.DECLINE)
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val stacked = maxWidth < 284.dp * LocalDensity.current.fontScale
                        val buttons: @Composable (Modifier) -> Unit = { size ->
                            BubbleOutlinedButton(decline, size, enabled) { Text(stringResource(R.string.reminder_not_now)) }
                            BubbleButton({ change(DeadlineChoice.ENABLE) }, size, enabled) { Text(stringResource(R.string.reminder_enable)) }
                        }
                        if (stacked) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            buttons(Modifier.fillMaxWidth())
                        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            buttons(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

internal fun MainActivity.commitDeadline(section: ReminderSection, choice: Int) {
    if (choice == DeadlineChoice.UNSEEN || section.name in habitReminders.ui.value.state.dueAsked) return
    habitReminders.deadline(section, choice == DeadlineChoice.ENABLE, origin = Origin.FORM)
    if (choice == DeadlineChoice.ENABLE) requestReminderPermission()
}
