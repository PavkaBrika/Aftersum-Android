package com.breckneck.debtbook.goal.ui

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.WithRegionalCalendarLocale
import com.breckneck.deptbook.domain.util.LedgerDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoalDatePickerDialog(
    selectedDay: String?,
    firstSelectableMillis: Long,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    lastSelectableMillis: Long = Long.MAX_VALUE,
) = WithRegionalCalendarLocale { dateFormatter ->
    val selectableDates = remember(firstSelectableMillis, lastSelectableMillis) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                utcTimeMillis in firstSelectableMillis..lastSelectableMillis
        }
    }
    val configuration = LocalConfiguration.current
    val compact = configuration.screenWidthDp < 380 ||
        configuration.screenHeightDp < 560 || configuration.fontScale > 1.2f
    val selected = selectedDay?.let(LedgerDate::pickerMillis)?.takeIf(selectableDates::isSelectableDate)
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = selected,
        initialDisplayMode = if (compact) DisplayMode.Input else DisplayMode.Picker,
        selectableDates = selectableDates,
    )
    val selection = picker.selectedDateMillis?.takeIf(selectableDates::isSelectableDate)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = selection != null,
                onClick = { selection?.let { onSelect(LedgerDate.dayFromPickerMillis(it)) } },
            ) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        DatePicker(state = picker, dateFormatter = dateFormatter, showModeToggle = !compact)
    }
}
