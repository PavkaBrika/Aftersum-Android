package com.breckneck.debtbook.core.onboarding

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CallMade
import androidx.compose.material.icons.outlined.CallReceived
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.bubbleColors

internal enum class FirstEntryChoice { EXPENSE, INCOME, DEBT, GOAL }

private data class EntryOption(
    val choice: FirstEntryChoice,
    @StringRes val title: Int,
    @StringRes val description: Int,
    val icon: ImageVector,
)

private val entryOptions = listOf(
    EntryOption(FirstEntryChoice.EXPENSE, R.string.finance_add_expense, R.string.first_entry_expense_description, Icons.Outlined.CallMade),
    EntryOption(FirstEntryChoice.INCOME, R.string.finance_add_income, R.string.first_entry_income_description, Icons.Outlined.CallReceived),
    EntryOption(FirstEntryChoice.DEBT, R.string.first_entry_add_debt, R.string.first_entry_debt_description, Icons.Outlined.MenuBook),
    EntryOption(FirstEntryChoice.GOAL, R.string.goal_create, R.string.first_entry_goal_description, Icons.Outlined.Flag),
)

@Composable
internal fun OnboardingScreen(
    insets: PaddingValues,
    onChoose: (FirstEntryChoice) -> Unit,
    onExample: () -> Unit,
    onSkip: () -> Unit,
) {
    val colors = bubbleColors()
    Box(
        Modifier.fillMaxSize().padding(insets).padding(horizontal = 16.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxSize().padding(vertical = 8.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.first_entry_title),
                    Modifier.padding(top = 12.dp, bottom = 16.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp,
                    ),
                    color = colors.ink,
                )
                val shape = RoundedCornerShape(20.dp)
                Surface(
                    shape = shape,
                    color = colors.paper,
                    modifier = Modifier.fillMaxWidth().border(1.dp, colors.border, shape),
                ) {
                    Column {
                        entryOptions.forEachIndexed { index, option ->
                            if (index > 0) HorizontalDivider(color = colors.border)
                            Surface(onClick = { onChoose(option.choice) }, color = colors.paper) {
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        option.icon, null, Modifier.size(24.dp),
                                        tint = if (option.choice == FirstEntryChoice.EXPENSE) colors.danger else colors.action,
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            stringResource(option.title),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = colors.ink,
                                        )
                                        Text(
                                            stringResource(option.description),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.muted,
                                        )
                                    }
                                    Icon(
                                        Icons.AutoMirrored.Outlined.KeyboardArrowRight, null,
                                        Modifier.size(20.dp), tint = colors.muted,
                                    )
                                }
                            }
                        }
                    }
                }
                OnboardingLink(R.string.first_entry_example, onExample)
            }
            OnboardingLink(R.string.first_entry_skip, onSkip)
        }
    }
}

@Composable
private fun OnboardingLink(@StringRes label: Int, onClick: () -> Unit) {
    TextButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(label), textAlign = TextAlign.Center, color = bubbleColors().action)
    }
}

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
                style = MaterialTheme.typography.titleMedium, color = colors.ink,
            )
            Text(
                stringResource(description), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, color = colors.muted,
            )
        }
    }
}
