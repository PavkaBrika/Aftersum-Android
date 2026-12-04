package com.breckneck.debtbook.core.notice

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.bubbleColors

@Composable
internal fun EmergencyNoticeDialog(notice: EmergencyNotice, onDismiss: () -> Unit) {
    val colors = bubbleColors()
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false),
        containerColor = colors.paper,
        titleContentColor = colors.ink,
        textContentColor = colors.ink,
        title = { Text(notice.title) },
        text = { Text(notice.message, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.notice_got_it)) } },
    )
}
