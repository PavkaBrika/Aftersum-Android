package com.breckneck.debtbook.settings.ads

import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.openSettingsIntent
import java.text.NumberFormat

internal const val PURCHASE_OFFER_URL = "https://pavkabrika.github.io/Aftersum-Android/offer.html"

private fun priceInRubles(priceKopecks: Int): String =
    NumberFormat.getNumberInstance().format(priceKopecks / 100.0)

@Composable
internal fun CheckoutButton(@StringRes label: Int, priceKopecks: Int, enabled: Boolean, onClick: () -> Unit) {
    BubbleButton(onClick, Modifier.fillMaxWidth(), enabled = enabled) {
        Text(stringResource(label, priceInRubles(priceKopecks)), textAlign = TextAlign.Center)
    }
}

@Composable
internal fun lifetimePrice(priceKopecks: Int): String {
    val price = priceInRubles(priceKopecks)
    return stringResource(R.string.remove_ads_lifetime_price, stringResource(R.string.remove_ads_promo_price, price))
}

@Composable
internal fun AdRemovalPrice(priceKopecks: Int) {
    val colors = bubbleColors()
    Surface(shape = RoundedCornerShape(18.dp), color = colors.mint, contentColor = colors.onMint) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                lifetimePrice(priceKopecks),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.remove_ads_device_limit),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun Modifier.onPurchaseActionVisible(enabled: Boolean, onShown: () -> Unit): Modifier {
    var visible by remember { mutableStateOf(false) }
    val active = enabled && LocalRouteActive.current && LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(active, visible) {
        if (active && visible) onShown()
    }
    return onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }
}

@Composable
internal fun PurchaseOfferLink(screen: CheckoutScreen, analytics: PurchaseAnalytics, enabled: Boolean) {
    val context = LocalContext.current
    val colors = bubbleColors()
    var shown by rememberSaveable(screen) { mutableStateOf(false) }
    val promo = screen == CheckoutScreen.Paywall
    val consentText = if (promo) R.string.remove_ads_offer_consent else R.string.remove_ads_purchase_consent
    val consent = AnnotatedString.fromHtml(
        htmlString = stringResource(consentText, PURCHASE_OFFER_URL),
        linkStyles = TextLinkStyles(
            style = SpanStyle(color = colors.action, textDecoration = TextDecoration.Underline),
        ),
        linkInteractionListener = LinkInteractionListener {
            analytics.offerLink(screen, pressed = true)
            context.openSettingsIntent(Intent(Intent.ACTION_VIEW, PURCHASE_OFFER_URL.toUri()))
        },
    )
    Text(
        text = if (enabled) consent else AnnotatedString(consent.text),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = if (promo) 6.dp else 0.dp)
            .onPurchaseActionVisible(enabled && !shown) {
                shown = true
                analytics.offerLink(screen, pressed = false)
            },
        color = colors.muted,
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center,
    )
}
