package com.breckneck.debtbook.settings.plus

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.core.planning.LocalPlanEvents
import com.breckneck.debtbook.core.planning.PlanEvents
import com.breckneck.debtbook.core.ui.components.bubbleSparkPath
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.planning.PlanAction
import com.breckneck.debtbook.core.planning.planExposure
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.subscription.PlusOffer
import com.breckneck.debtbook.core.subscription.PlusPlan
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.theme.*

@Composable
internal fun PlusPayment(
    selection: PlusSelection,
    busy: Boolean,
    buy: ((PlusOffer, PlanEvents?) -> Unit)?,
    modifier: Modifier = Modifier,
    fromExample: Boolean = false,
) {
    val offer = selection.offer
    val pending = selection.status.pending != null
    val enabled = buy != null && !busy && selection.valid
    val action = if (pending) PlanAction.CONTINUE else PlanAction.BUY
    val colors = bubbleColors()
    val events = LocalPlanEvents.current
    val formatted = price(offer.price)
    val amount = if (!offer.recurring || pending) formatted else
        stringResource(if (offer.plan == PlusPlan.YEAR) R.string.plus_auto_year else R.string.plus_auto_month, formatted)
    val label = stringResource(when {
        pending -> R.string.plus_continue
        fromExample -> R.string.plus_connect
        else -> R.string.plus_buy
    }, amount)
    // The gradient owns the single shadow. Keep Bubble's ripple, shape and touch behaviour.
    RaisedCardContent {
        BubbleButton(
            onClick = { buy?.invoke(offer, events) },
            modifier = modifier.testTag(if (fromExample) "exampleBuy" else "plusBuy").planExposure(action, enabled)
                .heightIn(min = 54.dp).paymentGlow(enabled),
            enabled = enabled,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.Transparent, contentColor = colors.onAction,
                disabledContainerColor = colors.fill, disabledContentColor = colors.muted,
            ),
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(22.dp), color = colors.muted, strokeWidth = 2.dp)
            } else {
                if (enabled) {
                    val ink = if (LocalDebtBookDarkTheme.current) colors.onAction else illustrationMint
                    Spacer(Modifier.size(21.dp).drawWithCache {
                        val main = bubbleSparkPath(size.width * .43f)
                        val small = bubbleSparkPath(size.width * .19f)
                        onDrawBehind {
                            translate(size.width * .43f, size.height * .56f) { drawPath(main, ink) }
                            translate(size.width * .84f, size.height * .2f) { drawPath(small, ink) }
                        }
                    })
                    Spacer(Modifier.width(8.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, style = MaterialTheme.typography.titleMedium.bubbleHeading(), textAlign = TextAlign.Center)
                    if (BuildConfig.DEBUG && enabled) {
                        val note = if (BuildConfig.PLUS_DEMO) R.string.plus_demo_payment else R.string.remove_ads_test_mode
                        Text(stringResource(note), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.paymentGlow(enabled: Boolean): Modifier {
    if (!enabled) return this
    val colors = bubbleColors()
    val dark = LocalDebtBookDarkTheme.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val moving = LocalRouteActive.current && lifecycle == Lifecycle.State.RESUMED &&
        LocalContext.current.screenAnimationsEnabled()
    val sweep = if (moving) rememberInfiniteTransition(label = "Plus payment").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1150, delayMillis = 3450, easing = LinearEasing)),
        label = "Payment highlight",
    ) else null
    return dropShadow(
        RoundedCornerShape(28.dp),
        Shadow(radius = 11.dp, offset = DpOffset(0.dp, 4.dp), color = colors.action.copy(alpha = if (dark) .17f else .32f)),
    ).drawWithCache {
        val accent = if (dark) colors.incomingOnHero else lerp(colors.action, colors.heroBorder, .68f)
        val fill = Brush.linearGradient(listOf(colors.action, accent, colors.action))
        val shape = Path().apply { addRoundRect(RoundRect(size.toRect(), CornerRadius(28.dp.toPx()))) }
        val beam = size.width * .32f
        val shine = Brush.linearGradient(
            0f to Color.Transparent, .4f to Color.White.copy(alpha = .07f),
            .54f to Color.White.copy(alpha = .28f), .66f to Color.White.copy(alpha = .10f),
            1f to Color.Transparent, start = Offset.Zero, end = Offset(beam, size.height * .5f),
        )
        onDrawBehind {
            drawPath(shape, fill)
            val progress = sweep?.value ?: 0f
            if (progress > 0f && progress < 1f) {
                clipPath(shape) {
                    translate(left = (size.width + 2f * beam) * progress - beam) {
                        drawRect(shine, topLeft = Offset(-beam, 0f), size = Size(beam * 3, size.height))
                    }
                }
            }
        }
    }
}
