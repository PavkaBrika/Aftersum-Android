package com.breckneck.debtbook.debt.details

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.AnimatedAmount
import com.breckneck.debtbook.core.ui.components.BubbleGroupedRow
import com.breckneck.debtbook.core.ui.components.BubbleListRow
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.main.signedMoney
import com.breckneck.deptbook.domain.model.CardJournal
import com.breckneck.deptbook.domain.model.JournalKind
import com.breckneck.deptbook.domain.model.JournalMovement
import com.breckneck.deptbook.domain.model.JournalSort
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyDisplay

@Composable
internal fun CardJournalList(
    journal: CardJournal,
    sort: JournalSort,
    currency: String,
    enabled: Boolean,
    padding: PaddingValues,
    scroll: LazyListState,
    refreshFailed: Boolean,
    onRetry: () -> Unit,
    sortButton: @Composable () -> Unit,
    onRowClick: (JournalMovement) -> Unit,
) {
    val colors = bubbleColors()
    val movements = remember(journal, sort) { journal.sortedMovements(sort) }
    LazyColumn(Modifier.fillMaxSize().testTag("cardJournal"), state = scroll, contentPadding = padding) {
        item("journalBalance") {
            Surface(
                Modifier.fillMaxWidth().testTag("journalBalance"),
                shape = MaterialTheme.shapes.extraLarge, color = colors.hero, contentColor = colors.onHero,
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(16.dp), tint = colors.heroMuted)
                        Text(stringResource(R.string.journal_balance), color = colors.heroMuted,
                            style = MaterialTheme.typography.labelLarge)
                    }
                    val balance = journal.displayBalance
                    AnimatedAmount(balance, balance.signedMoney(currency),
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold))
                }
            }
        }
        if (refreshFailed) item("journalRefreshError") {
            Text(stringResource(R.string.debt_history_refresh_failed), color = colors.danger)
            BubbleOutlinedButton(onRetry) { Text(stringResource(R.string.history_retry)) }
        }
        item("journalTitle") {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.journal_all_entries), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                sortButton()
            }
        }
        if (journal.movements.isEmpty()) item("journalEmpty") {
            Text(stringResource(R.string.journal_empty), color = colors.muted)
        }
        journalMovementItems(movements, currency, enabled, onRowClick = onRowClick)
    }
}

internal fun LazyListScope.journalMovementItems(
    movements: List<JournalMovement>,
    currency: String,
    enabled: Boolean,
    rowTag: (JournalMovement) -> String = { "journal-${it.key}" },
    onRowClick: (JournalMovement) -> Unit,
) {
    itemsIndexed(movements, key = { _, row -> row.key }) { index, row ->
        BubbleGroupedRow(index, movements.size, Modifier.animateItem()) {
            JournalMovementRow(row, currency, enabled, Modifier.testTag(rowTag(row))) { onRowClick(row) }
        }
    }
}

@Composable
internal fun ContinueAsJournal(enabled: Boolean, onClick: () -> Unit) {
    val colors = bubbleColors()
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("continueAsJournal"),
        color = colors.mint, contentColor = colors.onMint, shape = MaterialTheme.shapes.large,
        onClick = onClick, enabled = enabled,
    ) {
        BubbleListRow(
            Modifier.padding(12.dp),
            leading = {
                Icon(Icons.AutoMirrored.Outlined.MenuBook, null,
                    Modifier.background(colors.paper, RoundedCornerShape(12.dp)).padding(10.dp).size(20.dp))
            },
            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp)) },
        ) {
            Text(stringResource(R.string.journal_continue), fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.journal_continue_description), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun JournalMovementRow(row: JournalMovement, currency: String, enabled: Boolean,
    modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = bubbleColors()
    val debt = row as? JournalMovement.Debt
    val cancelled = debt?.row?.cancelled == true
    val type = when (row.kind) {
        JournalKind.ENTRY, JournalKind.EARLY -> stringResource(R.string.journal_entry)
        else -> stringResource(requireNotNull(debt).row.historyTitle())
    }
    val note = row.comment?.takeIf { it.isNotBlank() }
    val title = if (row.kind == JournalKind.REPAYMENT) type else note ?: type
    val detail = when (row.kind) {
        JournalKind.LOAN -> listOfNotNull(
            type.takeIf { note != null },
            debt?.loan?.let { stringResource(R.string.debt_remaining,
                MoneyDisplay.formatExact(it.remaining, currency), currency) },
            debt?.row?.dueDay?.let { "${stringResource(R.string.debt_deadline)} ${LedgerDate.display(it)}" },
        ).joinToString(" · ")
        JournalKind.REPAYMENT -> listOfNotNull(debt?.loan?.original?.info, note).joinToString(" · ")
        else -> null
    }
    val icon = when (row.kind) {
        JournalKind.LOAN -> Icons.AutoMirrored.Outlined.MenuBook
        JournalKind.REPAYMENT -> Icons.Outlined.History
        else -> Icons.AutoMirrored.Outlined.Notes
    }
    val amount = row.amount.signedMoney(currency)
    val decoration = TextDecoration.LineThrough.takeIf { cancelled }
    BoxWithConstraints(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(12.dp),
    ) {
        val amountWidth = maxWidth * .43f
        BubbleListRow(
            leading = {
                Icon(icon, null, Modifier.background(colors.fill, RoundedCornerShape(12.dp)).padding(8.dp).size(16.dp),
                    tint = colors.muted)
            },
            trailing = {
                Text(amount, Modifier.widthIn(max = amountWidth), textAlign = TextAlign.End,
                    color = if (row.amount.signum() < 0) colors.danger else colors.onMint,
                    fontWeight = FontWeight.SemiBold, textDecoration = decoration)
            },
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, textDecoration = decoration)
            Text(listOfNotNull(LedgerDate.display(row.day), detail?.takeIf { it.isNotBlank() }).joinToString(" · "),
                color = colors.muted, style = MaterialTheme.typography.bodySmall, textDecoration = decoration)
        }
    }
}
