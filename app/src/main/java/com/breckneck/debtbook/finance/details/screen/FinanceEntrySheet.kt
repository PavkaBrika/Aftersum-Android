package com.breckneck.debtbook.finance.details.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.ui.components.BubbleBottomSheet
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.debtbook.core.ui.components.ConfirmationContent
import com.breckneck.debtbook.core.ui.components.sheetActionColors
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.financeActionColors
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate

internal enum class FinanceEntryAction { EDIT, REPEAT_TODAY }

@Composable
internal fun FinanceEntrySheet(
    entry: Finance,
    categoryName: String,
    direction: FinanceCategoryState,
    deleting: Boolean,
    deleteFailed: Boolean,
    onOpenForm: (FinanceEntryAction) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = bubbleColors()
    var confirmDelete by rememberSaveable(entry.id) { mutableStateOf(false) }
    var pendingAction by rememberSaveable(entry.id) { mutableStateOf<FinanceEntryAction?>(null) }
    BubbleBottomSheet(
        onDismiss = { pendingAction?.let(onOpenForm) ?: onDismiss() },
        dismissEnabled = !deleting,
        hideRequested = pendingAction != null,
    ) { interactive, close ->
        val date = regionalDate(entry.calendarDay ?: LedgerDate.fromDate(entry.date))
        val amount = entry.sum.financeMoney(entry.currency)
        val comment = entry.info?.takeIf { it.isNotBlank() }
        AnimatedContent(confirmDelete, label = "Entry deletion") { confirming ->
            val enabled = interactive && confirming == confirmDelete
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (confirming) {
                    ConfirmationContent(
                        title = stringResource(R.string.finance_delete_entry),
                        message = stringResource(R.string.finance_delete_entry_message),
                        confirmText = stringResource(R.string.delete),
                        dismissText = stringResource(R.string.cancel),
                        onConfirm = onDelete,
                        onDismiss = close,
                        enabled = enabled,
                        errorMessage = if (deleteFailed) stringResource(R.string.history_change_failed) else null,
                        details = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("$date · $amount", style = MaterialTheme.typography.titleMedium)
                                if (comment != null) {
                                    Text(comment, maxLines = 2, overflow = TextOverflow.Ellipsis, color = colors.muted)
                                }
                            }
                        },
                    )
                } else {
                    BubbleSheetHeader(amount, close, enabled = enabled)
                    Text("$categoryName · $date", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                    comment?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    BubbleButton(
                        onClick = { pendingAction = FinanceEntryAction.REPEAT_TODAY },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        colors = financeActionColors(direction),
                    ) {
                        Icon(Icons.Outlined.Repeat, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.finance_repeat_today), Modifier.padding(start = 8.dp))
                    }
                    BubbleOutlinedButton(
                        onClick = { pendingAction = FinanceEntryAction.EDIT },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                    ) {
                        Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.finance_edit_entry), Modifier.padding(start = 8.dp))
                    }
                    BubbleButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        colors = sheetActionColors(colors.dangerContainer, colors.danger),
                    ) {
                        Icon(Icons.Outlined.Delete, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.delete), Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}
