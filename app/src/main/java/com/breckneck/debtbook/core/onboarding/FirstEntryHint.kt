package com.breckneck.debtbook.core.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading

@Composable
internal fun FirstEntryHint(section: FirstEntrySection, modifier: Modifier = Modifier, income: Boolean = false) {
    val (title, description, icon) = when (section) {
        FirstEntrySection.FINANCES -> if (income) {
            Triple(R.string.first_entry_income_title, R.string.first_entry_income_hint, Icons.Outlined.AccountBalanceWallet)
        } else {
            Triple(R.string.first_entry_expense_title, R.string.first_entry_expense_hint, Icons.Outlined.AccountBalanceWallet)
        }
        FirstEntrySection.DEBTS ->
            Triple(R.string.first_entry_debt_title, R.string.first_entry_debt_hint, Icons.Outlined.MenuBook)
        FirstEntrySection.GOALS ->
            Triple(R.string.first_entry_goal_title, R.string.first_entry_goal_hint, Icons.Outlined.Flag)
    }
    val colors = bubbleColors()
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 380.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, null, Modifier.size(32.dp), tint = colors.action)
            Text(
                stringResource(title), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium.bubbleHeading(), color = colors.ink,
            )
            Text(
                stringResource(description), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, color = colors.muted,
            )
        }
    }
}
