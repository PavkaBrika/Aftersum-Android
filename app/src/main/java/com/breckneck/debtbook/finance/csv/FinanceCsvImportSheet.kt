package com.breckneck.debtbook.finance.csv

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleBottomSheet
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun FinanceCsvImportSheet(
    defaultCurrency: String,
    onDismiss: () -> Unit,
    onFileSelected: (Uri) -> Unit,
) {
    var selectedFile by rememberSaveable { mutableStateOf<Uri?>(null) }
    var templateFailed by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) selectedFile = uri
    }
    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.contentResolver
    val template = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(resolver.openOutputStream(uri, "wt")).use { output ->
                        // The sample stays readable in editors that guess a legacy encoding.
                        output.write(financeCsvTemplate(defaultCurrency).toByteArray(Charsets.US_ASCII))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                templateFailed = true
            }
        }
    }
    BubbleBottomSheet(
        onDismiss = { selectedFile?.let(onFileSelected) ?: onDismiss() },
        hideRequested = selectedFile != null,
    ) { enabled, close ->
        BubbleSheetHeader(stringResource(R.string.csv_title), close, enabled = enabled)
        Text(stringResource(R.string.csv_intro))
        if (templateFailed) Text(stringResource(R.string.csv_template_failed), color = bubbleColors().danger)
        BubbleButton({ picker.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth(), enabled = enabled) {
            Text(stringResource(R.string.csv_choose))
        }
        BubbleOutlinedButton(
            onClick = {
                templateFailed = false
                template.launch("aftersum-history.csv")
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
        ) { Text(stringResource(R.string.csv_template)) }
    }
}
