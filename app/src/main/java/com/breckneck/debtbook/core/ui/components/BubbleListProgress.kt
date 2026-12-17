package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay

@Composable
internal fun BubbleListProgress(modifier: Modifier = Modifier) {
    var showProgress by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(200)
        showProgress = true
    }
    if (showProgress) LinearProgressIndicator(modifier.fillMaxWidth())
}
