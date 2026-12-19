package com.breckneck.debtbook.settings.ads

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleListRow
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import java.util.Date

@Composable
internal fun TransferContent(
    options: TransferOptions,
    enabled: Boolean,
    busy: Boolean,
    error: String?,
    analytics: PurchaseAnalytics,
    close: () -> Unit,
    product: DeviceProduct = DeviceProduct.ADS,
    onConfirm: (String) -> Unit,
) {
    val colors = bubbleColors()
    val devices = options.devices
    val active = enabled && LocalRouteActive.current && LocalWindowInfo.current.isWindowFocused
    val shown = rememberSaveable { arrayListOf<String>() }
    val context = LocalContext.current
    val date = DateFormat.getMediumDateFormat(context)
    val time = DateFormat.getTimeFormat(context)
    fun localDateTime(millis: Long) = Date(millis).let { "${date.format(it)}, ${time.format(it)}" }
    BubbleSheetHeader(
        title = stringResource(R.string.remove_ads_transfer_title),
        onClose = {
            analytics.transferAction(TransferAction.Close, pressed = true, product = product)
            close()
        },
        enabled = enabled,
        modifier = transferImpression(active, analytics, shown, product),
    )
    if (options.retryAt > 0) {
        Text(
            stringResource(R.string.remove_ads_transfer_wait, localDateTime(nextTransferMinute(options.retryAt))),
            color = colors.muted,
        )
        return
    }
    var selected by rememberSaveable(options) { mutableStateOf(devices.singleOrNull()?.slot) }
    val canConfirm = enabled && devices.any { it.slot == selected }
    AnimatedVisibility(
        visibleState = remember { MutableTransitionState(false).apply { targetState = true } },
        enter = fadeIn() + scaleIn(initialScale = .98f),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(
                when {
                    product == DeviceProduct.PLUS -> R.string.plus_transfer_select
                    devices.size == 1 -> R.string.remove_ads_transfer_gift
                    else -> R.string.remove_ads_transfer_paid
                },
            ))
            val choose = devices.size > 1
            BubbleGroup(if (choose) Modifier.selectableGroup() else Modifier) {
                devices.forEach { device ->
                    val checked = selected == device.slot
                    val select = if (choose) {
                        Modifier.selectable(checked, enabled, Role.RadioButton) {
                            if (!checked) {
                                selected = device.slot
                                analytics.transferAction(TransferAction.Select, pressed = true, product = product)
                            }
                        }.then(transferImpression(active && !checked, analytics, shown, product, TransferAction.Select))
                    } else Modifier
                    BubbleListRow(
                        modifier = select.padding(horizontal = 16.dp, vertical = 14.dp),
                        trailing = {
                            if (choose) RadioButton(
                                selected = checked, onClick = null, enabled = enabled,
                                colors = RadioButtonDefaults.colors(selectedColor = colors.action),
                            )
                        },
                    ) {
                        Text(device.model, style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.remove_ads_transfer_since, localDateTime(device.activatedAt)),
                            style = MaterialTheme.typography.bodySmall, color = colors.muted,
                        )
                    }
                }
            }
            Text(
                stringResource(if (product == DeviceProduct.PLUS) R.string.plus_transfer_warning
                    else R.string.remove_ads_transfer_warning),
                style = MaterialTheme.typography.bodyMedium, color = colors.muted,
            )
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            BubbleButton(
                onClick = { selected?.let(onConfirm) },
                modifier = Modifier.fillMaxWidth().then(
                    transferImpression(active && canConfirm, analytics, shown, product, TransferAction.Confirm),
                ),
                enabled = canConfirm,
            ) { Text(stringResource(R.string.remove_ads_transfer_action)) }
        }
    }
}

@Composable
private fun transferImpression(
    active: Boolean,
    analytics: PurchaseAnalytics,
    shown: MutableList<String>,
    product: DeviceProduct,
    action: TransferAction? = null,
): Modifier {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(active, visible, action) {
        val key = action?.value ?: "screen"
        if (active && visible && key !in shown) {
            shown.add(key)
            if (action == null) analytics.transferShown(product)
            else analytics.transferAction(action, pressed = false, product = product)
        }
    }
    return Modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }
}
