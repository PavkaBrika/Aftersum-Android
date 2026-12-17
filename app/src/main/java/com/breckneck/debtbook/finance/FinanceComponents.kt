package com.breckneck.debtbook.finance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.breckneck.debtbook.common.WithRegionalCalendarLocale
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleDirectionTabs
import com.breckneck.debtbook.core.ui.theme.LocalDebtBookDarkTheme
import com.breckneck.debtbook.core.ui.theme.LocalMainTabStyle
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.util.GetFinanceCategoryNameInLocalLanguage
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyDisplay
import java.math.BigDecimal
import java.util.Currency

internal val financeDirections = listOf(FinanceCategoryState.EXPENSE, FinanceCategoryState.INCOME)

internal fun financeRecordLabel(direction: FinanceCategoryState): Int =
    if (direction == FinanceCategoryState.EXPENSE) R.string.finance_add_expense else R.string.finance_add_income

@Composable
internal fun financeActionColors(direction: FinanceCategoryState): ButtonColors {
    val colors = bubbleColors()
    if (direction == FinanceCategoryState.INCOME) {
        return ButtonDefaults.buttonColors(containerColor = colors.action, contentColor = colors.onAction)
    }
    return if (LocalDebtBookDarkTheme.current) {
        ButtonDefaults.buttonColors(containerColor = Color(0xFFF1AD99), contentColor = Color(0xFF3F2020))
    } else {
        ButtonDefaults.buttonColors(containerColor = Color(0xFF783B39), contentColor = Color(0xFFFFF4EB))
    }
}

@Composable
internal fun financeOverviewTabColors(direction: FinanceCategoryState): ButtonColors {
    if (direction == FinanceCategoryState.EXPENSE) return financeActionColors(direction)
    val colors = bubbleColors()
    return ButtonDefaults.buttonColors(
        containerColor = colors.selectedTab,
        contentColor = if (LocalDebtBookDarkTheme.current) colors.onAction else colors.onMint,
    )
}

@Composable
internal fun FinanceDirection(
    selected: FinanceCategoryState,
    enabled: Boolean = true,
    activeColors: ButtonColors = financeActionColors(selected),
    select: (FinanceCategoryState) -> Unit,
) {
    val colors = bubbleColors()
    BubbleDirectionTabs(financeDirections, selected, activeColors.containerColor, enabled, select) { direction, active ->
        Text(
            stringResource(if (direction == FinanceCategoryState.EXPENSE) R.string.expenses else R.string.revenues),
            color = if (active) activeColors.contentColor else colors.ink,
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

@Composable
internal fun FinanceCategory.localizedName() = GetFinanceCategoryNameInLocalLanguage().execute(this, LocalContext.current)

@Composable
internal fun CategoryBadge(category: FinanceCategory, modifier: Modifier = Modifier) {
    val symbol = if (LocalMainTabStyle.current) category.defaultSymbol() else null
    if (symbol == null) {
        Box(modifier.size(38.dp).background(category.badgeColor, CircleShape), contentAlignment = Alignment.Center) {
            Text(categoryGlyph(category.image), color = Color.Black)
        }
        return
    }
    val hue = category.badgeColor
    val dark = LocalDebtBookDarkTheme.current
    val tile = lerp(bubbleColors().paper, hue, if (dark) .18f else .31f)
    val tint = if (dark) lerp(hue, Color.White, .25f) else lerp(hue, Color.Black, .55f)
    Box(modifier.size(38.dp).background(tile, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        Icon(symbol, contentDescription = null, modifier = Modifier.size(21.dp), tint = tint)
    }
}

internal val FinanceCategory.badgeColor: Color get() = Color(color.toColorInt())

internal fun BigDecimal.financeMoney(currency: String): String {
    val symbol = if (currency == "RUB") "₽" else runCatching {
        Currency.getInstance(currency).symbol
    }.getOrDefault(currency)
    return MoneyDisplay.formatExact(this, currency) + "\u00a0" + symbol
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FinanceDatePicker(
    day: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    allowed: ClosedRange<String>? = null,
    confirmModifier: @Composable (Boolean) -> Modifier = { Modifier },
) = WithRegionalCalendarLocale { dateFormatter ->
    val compact = LocalConfiguration.current.let { it.screenWidthDp < 380 || it.screenHeightDp < 560 || it.fontScale > 1.2f }
    val dates = androidx.compose.runtime.remember(allowed) {
        if (allowed == null) DatePickerDefaults.AllDates else object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = LedgerDate.dayFromPickerMillis(utcTimeMillis) in allowed
            override fun isSelectableYear(year: Int) = year in allowed.start.take(4).toInt()..allowed.endInclusive.take(4).toInt()
        }
    }
    val picker = rememberDatePickerState(selectableDates = dates, initialSelectedDateMillis = LedgerDate.pickerMillis(day),
        initialDisplayMode = if (compact) DisplayMode.Input else DisplayMode.Picker)
    val selected = picker.selectedDateMillis?.let(LedgerDate::dayFromPickerMillis)
        ?.takeIf { allowed == null || it in allowed }
    DatePickerDialog(onDismissRequest = onDismiss, confirmButton = {
        TextButton({ selected?.let(onSelect) }, confirmModifier(selected != null), enabled = selected != null) { Text(stringResource(android.R.string.ok)) }
    }, dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } }) {
        DatePicker(picker, dateFormatter = dateFormatter, showModeToggle = !compact)
    }
}
