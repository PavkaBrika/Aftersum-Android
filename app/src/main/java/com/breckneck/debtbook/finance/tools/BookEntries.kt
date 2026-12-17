package com.breckneck.debtbook.finance.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.finance.details.screen.FinanceEntryAction
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.details.screen.FinanceEntrySheet
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.deptbook.domain.model.BookEntry

internal fun LazyListScope.bookEntries(
    entries: List<BookEntry>,
    trailingAction: (@Composable (BookEntry) -> Unit)? = null,
    action: PlanAction = PlanAction.OPEN_ENTRY,
    enabled: Boolean = true,
    onOpen: (BookEntry) -> Unit,
) {
    itemsIndexed(entries, key = { _, entry -> "entry-${entry.finance.id}" }) { index, entry ->
        val colors = bubbleColors()
        val direction = stringResource(if (entry.expense) R.string.expenses else R.string.revenues)
        BubbleGroupedRow(index, entries.size) {
            BubbleListRow(
                Modifier.planExposure(action, enabled).clickable(enabled = enabled, role = Role.Button,
                    onClick = planClick(action) { onOpen(entry) }).padding(12.dp),
                leading = { CategoryBadge(entry.category) },
                trailing = {
                    if (trailingAction == null) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = colors.muted)
                    } else {
                        trailingAction(entry)
                    }
                },
            ) {
                entry.finance.info?.takeIf(String::isNotBlank)?.let { Text(it, fontWeight = FontWeight.Medium) }
                Text(entry.finance.sum.financeMoney(entry.finance.currency), style = MaterialTheme.typography.titleLarge)
                Text(
                    "$direction · ${entry.category.localizedName()} · ${regionalDate(entry.day)}",
                    color = colors.muted, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
internal fun BookEntrySheet(
    entry: BookEntry,
    state: LedgerState<*>,
    onEdit: (BookEntry, FinanceEntryAction) -> Unit,
    onDelete: (BookEntry) -> Unit,
    dismiss: () -> Unit,
) {
    PlanTracking(PlanScreen.BOOK_ENTRY, LocalPlanEvents.current?.screen?.place) {
        FinanceEntrySheet(
            entry.finance, entry.category.localizedName(), entry.category.state,
            deleting = state.saving, deleteFailed = state.changeFailed,
            onOpenForm = { action -> dismiss(); onEdit(entry, action) },
            onDelete = { onDelete(entry) },
            onDismiss = dismiss,
        )
    }

}
