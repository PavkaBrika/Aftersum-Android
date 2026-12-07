package com.breckneck.debtbook.debt.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.PersonAvatar
import com.breckneck.debtbook.debt.main.localDay
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.PersonDebtHistory
import com.breckneck.deptbook.domain.util.DecimalInput
import java.math.BigDecimal

private const val exampleCurrency = "RUB"
private const val exampleDebtId = 1

@Composable
internal fun DebtExampleScreen(
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    onCreateDebt: () -> Unit,
) {
    val name = stringResource(R.string.debt_example_name)
    val colors = bubbleColors()
    val today = localDay()
    val debtDay = rememberSaveable { today }
    val debt = remember(debtDay) {
        DebtDomain(exampleDebtId, BigDecimal(2000), 1, null, debtDay, recordedAsLoan = true)
    }
    var payments by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val loan = remember(debt, payments) {
        val rows = payments.mapIndexed { index, value ->
            val id = index + 2
            DebtDomain(id, -value.toBigDecimal(), debt.idHuman, null, debt.date, repaymentOfId = debt.id,
                operationId = "example-$id")
        }
        requireNotNull(PersonDebtHistory.from(listOf(debt) + rows).loan(debt.id))
    }
    val practiced = payments.isNotEmpty()
    var openedWithAmount by rememberSaveable { mutableStateOf<String?>(null) }
    var amount by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<RepaymentError?>(null) }
    var saved by rememberSaveable { mutableStateOf(false) }

    BubbleScaffold(
        hostInsets = hostInsets,
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        topBar = {
            BubbleTopBar(name, onBack, hostInsets, leadingTitle = {
                PersonAvatar(debt.idHuman, photo = null, size = 28.dp)
            })
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().testTag("debtExampleList"),
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item("explanation") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.debt_example), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.debt_example_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    HorizontalDivider(Modifier.padding(top = 6.dp), color = colors.border)
                }
            }
            item("balance") {
                PersonDebtBalance(
                    loan.remaining, exampleCurrency, compact = true, receivableLabel = R.string.debt_example_receivable,
                )
            }
            item("loan") {
                LoanCard(
                    debt, loan.remaining, exampleCurrency, today, enabled = openedWithAmount == null,
                    repay = {
                        if (openedWithAmount == null) {
                            amount = DecimalInput.format(loan.remaining.min(BigDecimal(500)), currency = exampleCurrency)
                            error = null
                            saved = false
                            openedWithAmount = loan.remaining.toPlainString()
                        }
                    },
                    compact = true,
                    primaryRepayment = !practiced,
                )
            }
            items(loan.repayments, key = { it.id }) { move ->
                HistoryEntry(move, exampleCurrency, enabled = false)
            }
            item("actions") {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    val label = stringResource(R.string.debt_example_create_own)
                    if (practiced) {
                        BubbleButton(onCreateDebt, Modifier.fillMaxWidth()) { Text(label) }
                    } else {
                        BubbleOutlinedButton(onCreateDebt, Modifier.fillMaxWidth()) { Text(label) }
                    }
                    TextButton(onBack) { Text(stringResource(R.string.debt_example_back)) }
                }
            }
        }
    }

    openedWithAmount?.toBigDecimal()?.let { remaining ->
        RepaymentEntrySheet(
            currency = exampleCurrency,
            amount = amount,
            remaining = remaining,
            originalDebtLabel = LocalContext.current.originalDebtLabel(debt, exampleCurrency),
            error = error,
            saved = saved,
            onAmountChange = {
                amount = it
                error = null
            },
            onSave = {
                if (!saved) {
                    val payment = DecimalInput.parse(amount, exampleCurrency, previous = remaining)
                    error = repaymentValidationError(payment, remaining)
                    if (error == null && payment != null) {
                        saved = true
                        payments = ArrayList(payments).apply { add(payment.toPlainString()) }
                    }
                }
            },
            onDismiss = { openedWithAmount = null },
        )
    }
}
