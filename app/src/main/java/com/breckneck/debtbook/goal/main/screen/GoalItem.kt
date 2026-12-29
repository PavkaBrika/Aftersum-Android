package com.breckneck.debtbook.goal.main.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.ui.components.AnimatedAmount
import com.breckneck.debtbook.core.ui.components.AnimatedLinearProgressIndicator
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.RibbonProgress
import com.breckneck.debtbook.core.ui.components.buttonPressScale
import com.breckneck.debtbook.core.ui.components.rememberAnimatedProgress
import com.breckneck.debtbook.core.ui.components.rememberButtonInteractions
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.RaisedCardContent
import com.breckneck.debtbook.core.ui.theme.bubbleAmount
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.finance.moneyLabel
import com.breckneck.debtbook.goal.main.model.GoalUi
import com.breckneck.debtbook.goal.ui.GoalCoverPhoto
import com.breckneck.debtbook.goal.ui.GoalDeleteButton
import com.breckneck.debtbook.goal.ui.goalCoverCornerRadius
import com.breckneck.debtbook.goal.ui.goalCoverHeight
import com.breckneck.debtbook.goal.ui.goalListCardContentPadding
import java.text.NumberFormat
import java.util.Locale

private const val FullProgressHoldMillis = 144
private const val CollapseMillis = 300
private val ThumbnailSize = 44.dp
private val ThumbnailTop = 8.dp

@Composable
internal fun GoalItem(
    goal: GoalUi,
    onOpen: () -> Unit,
    onAdd: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onResizing: (Boolean) -> Unit = {},
) {
    val colors = bubbleColors()
    val progress = rememberAnimatedProgress(goal.progress)
    val full by remember(progress) { derivedStateOf { progress.value == 1f } }
    val completion = updateTransition(goal.isReached && full, label = "Goal completion")
    if (completion.currentState != completion.targetState) {
        DisposableEffect(goal.goalId) {
            onResizing(true)
            onDispose { onResizing(false) }
        }
    }
    val fold by completion.animateFloat(
        transitionSpec = { tween(CollapseMillis, FullProgressHoldMillis) }, label = "Card collapse",
    ) { if (it) 1f else 0f }
    val check = completion.animateFloat(
        transitionSpec = { tween(160, FullProgressHoldMillis + CollapseMillis) }, label = "Completion check",
    ) { if (it) 1f else 0f }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(lerp(20.dp, 16.dp, fold)),
        color = lerp(colors.paper, colors.mint, fold),
        contentColor = colors.ink,
    ) {
        RaisedCardContent {
            // Keep a single image through the crossfade so Coil never swaps the cover mid-fold.
            goal.photoPath?.let { FoldingGoalCover(it, fold) }
            completion.AnimatedContent(
                contentAlignment = Alignment.TopStart,
                transitionSpec = {
                    val fade = fadeIn(tween(140, FullProgressHoldMillis + 100))
                    val enter = if (goal.photoPath != null && targetState) {
                        fade + slideInHorizontally(tween(CollapseMillis, FullProgressHoldMillis)) { it }
                    } else fade
                    (enter togetherWith fadeOut(tween(140, FullProgressHoldMillis))).using(
                        SizeTransform { _, _ -> tween(CollapseMillis, FullProgressHoldMillis) },
                    )
                },
            ) { compact ->
                if (compact) {
                    CompletedGoalRow(goal, check, onOpen, onDelete)
                } else {
                    GoalBalanceContent(goal, progress, onOpen, onTopUp = onAdd)
                }
            }
        }
    }
}

@Composable
private fun FoldingGoalCover(path: String, fold: Float) {
    val inset = goalListCardContentPadding
    GoalCoverPhoto(
        model = path,
        modifier = Modifier
            .padding(start = inset, top = lerp(inset, ThumbnailTop, fold), end = inset)
            .height(lerp(goalCoverHeight, ThumbnailSize, fold))
            .layout { measurable, constraints ->
                val width = androidx.compose.ui.util.lerp(constraints.maxWidth, ThumbnailSize.roundToPx(), fold)
                val image = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                layout(constraints.maxWidth, image.height) { image.placeRelative(0, 0) }
            },
        cornerRadius = lerp(goalCoverCornerRadius, 12.dp, fold),
    )
}

@Composable
private fun CompletedGoalRow(goal: GoalUi, check: State<Float>, onOpen: () -> Unit, onDelete: () -> Unit) {
    val colors = bubbleColors()
    val showCheck by remember(check) { derivedStateOf { check.value > 0f } }
    Row(Modifier.fillMaxWidth().padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = stringResource(R.string.history), onClick = onOpen)
                .heightIn(min = 60.dp).padding(start = if (goal.photoPath == null) 14.dp else goalListCardContentPadding, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val description = if (showCheck) stringResource(R.string.goal_reached) else null
            if (goal.photoPath == null) {
                Icon(
                    Icons.Outlined.Check, description,
                    Modifier.size(20.dp).drawWithContent {
                        clipRect(right = size.width * check.value) { this@drawWithContent.drawContent() }
                    }, tint = colors.onMint,
                )
            } else {
                Box(Modifier.align(Alignment.Top).padding(top = ThumbnailTop).size(ThumbnailSize)) {
                    Icon(
                        Icons.Outlined.Check, description,
                        Modifier.align(Alignment.BottomEnd).offset(4.dp, 4.dp).size(22.dp)
                            .graphicsLayer {
                                alpha = check.value
                                scaleX = check.value
                                scaleY = check.value
                            }
                            .background(colors.mint, CircleShape).padding(2.dp)
                            .background(colors.action, CircleShape).padding(2.dp),
                        tint = colors.onAction,
                    )
                }
            }
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(goal.name, style = MaterialTheme.typography.titleMedium.bubbleHeading(), color = colors.ink)
                Text(
                    stringResource(R.string.goal_balance, goal.savedAmount),
                    style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
                    color = colors.muted,
                )
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(16.dp), tint = colors.muted)
        }
        if (showCheck) GoalDeleteButton(goalName = goal.name, onDelete = onDelete)
        else Spacer(Modifier.size(48.dp))
    }
}

@Composable
internal fun GoalBalanceCard(goal: GoalUi, onTopUp: () -> Unit, modifier: Modifier = Modifier) {
    val colors = bubbleColors()
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = colors.mint,
        contentColor = colors.onMint,
        shadowElevation = BubbleElevation.Card,
    ) {
        RaisedCardContent {
            GoalBalanceContent(
                goal,
                rememberAnimatedProgress(goal.progress),
                onOpen = null,
                onTopUp = onTopUp.takeUnless { goal.isReached },
            )
        }
    }
}

@Composable
private fun GoalBalanceContent(
    goal: GoalUi,
    progress: State<Float>,
    onOpen: (() -> Unit)?,
    onTopUp: (() -> Unit)?,
) {
    Column {
        GoalBalanceSummary(goal, progress, onOpen)
        if (onTopUp != null && onOpen != null) {
            val colors = bubbleColors()
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.goal_target_caption, goal.totalAmount),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                val interactions = rememberButtonInteractions()
                FilledTonalButton(
                    interactionSource = interactions,
                    onClick = onTopUp,
                    modifier = Modifier.heightIn(min = 48.dp).buttonPressScale(interactions),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.mint, contentColor = colors.onMint),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    enabled = !goal.isReached,
                ) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.goal_top_up), Modifier.padding(start = 4.dp))
                }
            }
        } else if (onTopUp != null) {
            BubbleButton(
                onClick = onTopUp,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                enabled = !goal.isReached,
            ) {
                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                Text(stringResource(R.string.goal_top_up), Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun GoalBalanceSummary(goal: GoalUi, progress: State<Float>, onOpen: (() -> Unit)?) {
    val colors = bubbleColors()
    val listCard = onOpen != null
    val secondary = if (listCard) colors.muted else colors.onMint
    val cardModifier = if (onOpen == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onOpen)
    val bodyPadding = if (listCard) goalListCardContentPadding else 16.dp
    val status = when {
        goal.isReached && onOpen == null -> stringResource(R.string.goal_reached)
        goal.deadline == null -> null
        goal.isOverdue -> stringResource(R.string.goal_due_overdue, regionalDate(goal.deadline))
        else -> stringResource(R.string.goal_due_by, regionalDate(goal.deadline))
    }
    Column(cardModifier.fillMaxWidth().padding(
        start = bodyPadding, top = bodyPadding, end = bodyPadding, bottom = if (listCard) 4.dp else bodyPadding,
    ), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (goal.photoPath != null) {
            if (listCard) Spacer(Modifier.height(goalCoverHeight))
            else GoalCoverPhoto(goal.photoPath, cornerRadius = 15.dp)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (onOpen != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(goal.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.bubbleHeading())
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp), tint = secondary)
                }
            }
            if (status != null) {
                Text(
                    status,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (goal.isOverdue && !goal.isReached) colors.overdue else secondary,
                )
            }
            if (!listCard) {
                Text(stringResource(R.string.goal_saved_title), style = MaterialTheme.typography.labelLarge, color = secondary)
            }
            AnimatedAmount(
                value = goal.savedValue,
                label = goal.savedValue.moneyLabel(goal.currency),
                style = if (listCard) MaterialTheme.typography.headlineMedium.bubbleAmount()
                    else MaterialTheme.typography.displaySmall.bubbleAmount(),
            )
        }
        if (listCard) {
            GoalListProgress(goal, progress)
        } else {
            AnimatedLinearProgressIndicator(
                progress = progress, modifier = Modifier.fillMaxWidth(),
                color = colors.onMint, trackColor = colors.onMint.copy(alpha = 0.16f),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.goal_target_caption, goal.totalAmount),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondary,
                )
                GoalProgressPercent(goal, progress)
            }
        }
    }
}

@Composable
internal fun GoalListProgress(goal: GoalUi, progress: State<Float>) {
    val colors = bubbleColors()
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RibbonProgress(progress, colors.action, colors.fill, Modifier.weight(1f))
        GoalProgressPercent(
            goal, progress,
            Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun GoalProgressPercent(goal: GoalUi, progress: State<Float>, modifier: Modifier = Modifier) {
    val fraction = progress.value
    // At rest, keep the exact whole percent calculated from the monetary amounts.
    val percent = if (fraction == goal.progress) goal.percent else (fraction * 100).toInt()
    val locale = Locale.getDefault()
    val format = remember(locale) { NumberFormat.getPercentInstance(locale) }
    Text(
        text = remember(format, percent) { format.format(percent / 100.0) },
        modifier = modifier,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
    )
}
