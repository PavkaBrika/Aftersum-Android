package com.breckneck.debtbook.settings.ads

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleNoticeCard
import com.breckneck.debtbook.core.ui.components.inlineEnter
import com.breckneck.debtbook.core.ui.components.inlineExit
import com.breckneck.debtbook.core.ui.theme.bubbleColors

@StringRes
internal fun RemoveAdsUiState.purchaseMessage(): Int? = when {
    message == R.string.remove_ads_connection_error -> message
    purchase?.state == PurchaseState.Pending -> if (awaitingPaymentConfirmation) {
        R.string.remove_ads_pending
    } else {
        R.string.remove_ads_payment_unconfirmed
    }
    message != null -> message
    purchase?.state == PurchaseState.Refunded -> R.string.remove_ads_refunded
    purchase?.state == PurchaseState.Moved -> R.string.remove_ads_moved
    purchase?.state != PurchaseState.Available -> null
    canPay -> R.string.remove_ads_purchase_type
    !busy -> R.string.remove_ads_unavailable
    else -> null
}

@Composable
internal fun PurchaseMessage(
    @StringRes message: Int?,
    screen: CheckoutScreen,
    analytics: PurchaseAnalytics,
    enabled: Boolean,
    @StringRes pendingDetail: Int? = null,
    onHelp: () -> Unit,
) {
    val colors = bubbleColors()
    val promo = screen == CheckoutScreen.Paywall
    var helpShown by rememberSaveable(screen) { mutableStateOf(false) }
    AnimatedContent(
        targetState = message,
        transitionSpec = { (inlineEnter() togetherWith inlineExit).using(null) },
        label = "Purchase message",
    ) { current ->
        if (current == null) return@AnimatedContent
        val modifier = Modifier.padding(top = if (promo) 8.dp else 0.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
        val waiting = current == R.string.remove_ads_pending
        val failed = current == R.string.remove_ads_connection_error
        if (!waiting && !failed && current != R.string.remove_ads_payment_unconfirmed) {
            Text(
                stringResource(current), modifier,
                color = colors.muted,
                style = if (promo) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            )
            return@AnimatedContent
        }
        val active = enabled && current == message
        BubbleNoticeCard(
            title = stringResource(if (failed) R.string.remove_ads_check_failed else current),
            description = stringResource(
                if (failed) R.string.remove_ads_check_retry else pendingDetail ?: R.string.remove_ads_payment_status_hint,
            ),
            modifier = modifier,
            icon = if (waiting) Icons.Outlined.Schedule else Icons.Outlined.ErrorOutline,
            containerColor = if (waiting) colors.mint else colors.dangerContainer,
            contentColor = if (waiting) colors.onMint else colors.danger,
        ) {
            BubbleButton(
                onClick = {
                    analytics.paymentHelp(screen, pressed = true)
                    onHelp()
                },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                    .onPurchaseActionVisible(active && !helpShown) {
                        helpShown = true
                        analytics.paymentHelp(screen, pressed = false)
                    },
                enabled = active,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (waiting) colors.paper else colors.danger,
                    contentColor = if (waiting) colors.action else colors.paper,
                ),
            ) {
                Text(stringResource(R.string.remove_ads_payment_problem), textAlign = TextAlign.Center)
            }
        }
    }
}
