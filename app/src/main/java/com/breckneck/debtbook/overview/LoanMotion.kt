package com.breckneck.debtbook.overview

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

// Retain the old rows only during the return from a repayment. Never make a settled loan actionable.
internal class LoanExit(
    val rows: List<DatedLoan>,
    val goalsFirst: Boolean,
    val leaving: Set<Int>,
    private val arriving: Set<Int>,
) {
    val progress = Animatable(0f)

    fun Modifier.loanRowMotion(id: Int) = when (id) {
        in leaving -> clearAndSetSemantics {}.reveal { 1f - progress.value }
        in arriving -> reveal { progress.value }
        else -> this
    }

    fun Modifier.loanCardExit() = clearAndSetSemantics {}.reveal { 1f - progress.value }

    private fun Modifier.reveal(fraction: () -> Float) = clipToBounds().layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        layout(child.width, (child.height * fraction()).roundToInt()) {
            child.placeRelative(0, 0)
        }
    }.graphicsLayer { alpha = fraction() }
}

@Composable
internal fun rememberLoanExit(data: OverviewData, active: Boolean, expanded: Boolean): LoanExit? {
    val loans = data.urgentLoans
    val resumed by rememberUpdatedState(active)
    var previous by remember { mutableStateOf(loans) }
    var goalsFirst by remember { mutableStateOf(data.goalsFirst) }
    val exit = remember(loans, previous) {
        if (previous == loans) return@remember null
        val before = if (expanded) previous else previous.take(3)
        val after = if (expanded) loans else loans.take(3)
        val leaving = before.map { it.id }.toSet() - loans.map { it.id }.toSet()
        if (leaving.isEmpty()) null else {
            // In a collapsed card, the next loan grows into the vacated slot.
            val rows = after.toMutableList()
            before.forEachIndexed { index, old ->
                if (old.id in leaving) rows.add(index.coerceAtMost(rows.size), old)
            }
            LoanExit(rows, goalsFirst, leaving, after.map { it.id }.toSet() - before.map { it.id }.toSet())
        }
    }
    LaunchedEffect(loans, data.goalsFirst) {
        if (exit != null) {
            // The destination may be composed underneath the outgoing detail screen.
            snapshotFlow { resumed }.first { it }
            exit.progress.animateTo(1f, tween(220))
        }
        // Release old records as soon as the animation finishes.
        previous = loans
        goalsFirst = data.goalsFirst
    }
    return exit
}

@Composable
internal fun LoanDeadlineCard(
    data: OverviewData,
    exit: LoanExit?,
    expanded: Boolean,
    toggle: (Boolean) -> Unit,
    navigate: (OverviewTarget) -> Unit,
) {
    val loans = data.urgentLoans
    val card = if (loans.isEmpty()) exit?.run { Modifier.loanCardExit() } else null
    Box(card ?: Modifier) {
        DeadlineCard(
            Section.DEBTS, loans, data.today, expanded, toggle, { it.day }, navigate, rowKey = { it.id },
            visible = exit?.rows ?: if (expanded) loans else loans.take(3),
            rowModifier = if (exit == null || card != null) null else { loan -> with(exit) { Modifier.loanRowMotion(loan.id) } },
        ) { loan ->
            LoanRow(loan, data.today, navigate, enabled = exit?.leaving?.contains(loan.id) != true)
        }
    }
}
