package com.breckneck.debtbook.settings.plus

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.ads.openPurchaseSupportEmail
import com.breckneck.debtbook.settings.ads.DeviceProduct
import com.breckneck.debtbook.settings.ads.TransferContent

@Composable
internal fun PlusHelp(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @androidx.annotation.StringRes label: Int = R.string.plus_support,
) {
    val context = LocalContext.current
    val body = stringResource(R.string.plus_support_message)
    TextButton(
        onClick = planClick(PlanAction.HELP) { context.openPurchaseSupportEmail("Aftersum Plus", body) },
        modifier = modifier.planExposure(PlanAction.HELP, enabled),
        enabled = enabled,
    ) {
        Text(stringResource(label), color = bubbleColors().action)
    }
}

@Composable
internal fun RestorePlus(vm: PlusViewModel, ui: PlusUi, onDismiss: () -> Unit) {
    val events = LocalPlanEvents.current
    val code = rememberTextFieldState(if (ui.status?.blocked == true) ui.code.orEmpty() else "")
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    BubbleBottomSheet(
        onDismiss = onDismiss,
        dismissEnabled = !ui.busy,
        hideRequested = ui.restored,
    ) { enabled, close ->
        if (ui.transfer != null) {
            TransferContent(
                options = ui.transfer, enabled = enabled, busy = ui.busy,
                error = ui.restoreError?.let { stringResource(it) },
                analytics = vm.analytics, close = close, product = DeviceProduct.PLUS,
                onConfirm = { vm.restore(code.text.toString(), events, replace = it) },
            )
            return@BubbleBottomSheet
        }
        BubbleSheetHeader(
            stringResource(R.string.remove_ads_restore),
            planClick(PlanAction.CLOSE, close),
            enabled = enabled,
        )
        BubbleGroup {
            BubbleTextFieldRow(
                icon = Icons.Outlined.VpnKey,
                label = stringResource(R.string.remove_ads_recovery_title),
                state = code,
                placeholder = stringResource(R.string.remove_ads_restore_hint),
                enabled = enabled,
                errorMessage = ui.restoreError?.let { stringResource(it) },
                accepts = { it.length <= 60 },
                onChange = { vm.editCode() },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
            )
        }
        if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        val ready = enabled && code.text.isNotBlank()
        BubbleButton(
            onClick = planClick(PlanAction.CONFIRM_RESTORE) {
                keyboard?.hide()
                focus.clearFocus()
                vm.restore(code.text.toString(), events)
            },
            modifier = Modifier.fillMaxWidth().planExposure(PlanAction.CONFIRM_RESTORE, ready),
            enabled = ready,
        ) {
            Text(stringResource(R.string.remove_ads_restore_action))
        }
        PlusHelp(Modifier.fillMaxWidth(), enabled)
    }
}
