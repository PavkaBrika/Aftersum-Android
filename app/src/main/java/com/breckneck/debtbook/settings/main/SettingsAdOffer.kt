package com.breckneck.debtbook.settings.main

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.ui.theme.LocalDebtBookDarkTheme
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.core.ui.theme.illustrationMint
import com.breckneck.debtbook.settings.ads.lifetimePrice
import kotlin.math.PI
import kotlin.math.cos

@Composable
internal fun SettingsAdOffer(
    priceKopecks: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = bubbleColors()
    val shape = RoundedCornerShape(20.dp)
    val shadowAlpha = if (LocalDebtBookDarkTheme.current) .14f else .07f
    val artShare = if (LocalDensity.current.fontScale > 1.3f) .26f else .43f
    Row(
        modifier.fillMaxWidth().heightIn(min = 144.dp)
            // Platform elevation changes its cast shadow with position on screen. Match
            // the sections' visible shadow here without making it heavier than theirs.
            .dropShadow(
                shape = shape,
                shadow = Shadow(
                    radius = 5.dp,
                    color = Color.Black,
                    alpha = shadowAlpha,
                    offset = DpOffset(0.dp, 1.dp),
                ),
            )
            .clip(shape)
            .drawWithCache {
                val glow = Brush.radialGradient(
                    colors = listOf(lerp(colors.hero, colors.heroBorder, .6f), colors.hero),
                    center = Offset(size.width * .78f, size.height * .48f),
                    radius = size.width * .74f,
                )
                onDrawBehind { drawRect(glow) }
            }
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f - artShare).padding(start = 18.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.remove_ads),
                style = MaterialTheme.typography.titleLarge.bubbleHeading().copy(lineHeight = 24.sp),
                color = colors.onHero,
            )
            Text(
                stringResource(R.string.remove_ads_promo_description),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = colors.heroMuted,
            )
            if (priceKopecks != null) {
                Text(
                    lifetimePrice(priceKopecks),
                    style = MaterialTheme.typography.titleMedium.bubbleHeading(),
                    color = colors.onHero,
                )
                Text(
                    stringResource(R.string.remove_ads_purchase_type),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.heroMuted,
                )
            }
        }
        Box(Modifier.weight(artShare), contentAlignment = Alignment.CenterEnd) {
            AdOfferIllustration(Modifier.widthIn(max = 168.dp).fillMaxWidth().aspectRatio(168f / 136f))
        }
    }
}

@Composable
private fun AdOfferIllustration(modifier: Modifier) {
    val phase = if (LocalContext.current.screenAnimationsEnabled()) {
        val transition = rememberInfiniteTransition(label = "Offer stars")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 4_800, easing = LinearEasing)),
            label = "Twinkle cycle",
        )
    } else {
        null
    }
    Image(
        painterResource(R.drawable.settings_ad_offer),
        contentDescription = null,
        modifier = modifier.offerStars(phase),
    )
}

private fun Modifier.offerStars(phase: State<Float>?) = drawWithCache {
    val spark = Path().apply {
        moveTo(0f, -8f)
        quadraticTo(1f, -1f, 8f, 0f)
        quadraticTo(1f, 1f, 0f, 8f)
        quadraticTo(-1f, 1f, -8f, 0f)
        quadraticTo(-1f, -1f, 0f, -8f)
        close()
    }
    val starColor = illustrationMint
    onDrawWithContent {
        drawContent()
        val progress = phase?.value ?: 0f
        scale(size.width / 168f, size.height / 136f, pivot = Offset.Zero) {
            for (i in 0..1) {
                val x = if (i == 0) 127f else 30f
                val y = if (i == 0) 28f else 91f
                val wave = cos((progress + i / 6f) * 2.0 * PI).toFloat()
                translate(x, y) {
                    rotate(7f * wave, pivot = Offset.Zero) {
                        drawPath(spark, color = starColor, alpha = .83f + .13f * wave)
                    }
                }
            }
            drawCircle(starColor, radius = 2f, center = Offset(142f, 102f))
        }
    }
}
