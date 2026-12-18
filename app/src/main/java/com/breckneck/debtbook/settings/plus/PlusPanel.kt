package com.breckneck.debtbook.settings.plus

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.subscription.PlusOffer
import com.breckneck.debtbook.core.subscription.PlusStatus
import com.breckneck.debtbook.core.ui.components.BubbleIconButton
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import kotlin.math.roundToInt

private enum class Slot { Title, Checkout, Page }
private val maxPanelWidth = 520.dp

/** The catalog and checkout share one offer. The read-only catalog omits [buy]. */
@Composable
internal fun PlusPanel(
    place: PlusPlace,
    scroll: ScrollState,
    close: () -> Unit,
    offerStatus: PlusStatus?,
    intro: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    buy: ((PlusOffer, PlanEvents?) -> Unit)? = null,
    controls: @Composable ColumnScope.() -> Unit = {},
    footer: @Composable ColumnScope.(PlusOffer?) -> Unit = {},
) {
    val colors = bubbleColors()
    val safe = WindowInsets.safeDrawing
    val selection = offerStatus?.let { rememberPlusSelection(it) }
    Surface(modifier.fillMaxSize(), color = colors.hero, contentColor = colors.ink) {
        SubcomposeLayout(Modifier.fillMaxSize()) { bounds ->
            val loose = bounds.copy(minHeight = 0)
            val title = subcompose(Slot.Title) { PlusBar(close) }.single().measure(loose)
            val checkout = selection?.let {
                subcompose(Slot.Checkout) {
                    Box(
                        Modifier.fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, colors.background.copy(alpha = .45f))))
                            .windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        PlusPayment(it, busy, buy, Modifier.widthIn(max = maxPanelWidth).fillMaxWidth())
                    }
                }.single().measure(loose)
            }
            val footerHeight = checkout?.height ?: safe.getBottom(this)
            val page = subcompose(Slot.Page) {
                CompositionLocalProvider(LocalPlanViewport provides (title.height..bounds.maxHeight - footerHeight)) {
                    PlusPage(
                        place, scroll, bounds.maxHeight, title.height, footerHeight,
                        intro = {
                            intro()
                            if (selection != null) PlusPrices(selection, busy)
                        },
                    ) {
                        controls()
                        PlusBenefits(place, selection, busy, buy)
                        footer(selection?.offer)
                    }
                }
            }.single().measure(bounds)
            layout(bounds.maxWidth, bounds.maxHeight) {
                page.placeRelative(0, 0)
                title.placeRelative(0, 0)
                checkout?.placeRelative(0, bounds.maxHeight - checkout.height)
            }
        }
    }
}

@Composable
private fun PlusBar(close: () -> Unit) {
    val colors = bubbleColors()
    Box(
        Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        BubbleIconButton(
            onClick = planClick(PlanAction.CLOSE, close),
            modifier = Modifier.align(Alignment.CenterStart).testTag("plusBack").planExposure(PlanAction.CLOSE),
            diameter = 40.dp,
            containerColor = colors.onHero.copy(alpha = .10f),
        ) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), tint = colors.onHero)
        }
        Text(
            "Aftersum Plus",
            Modifier.align(Alignment.Center).padding(horizontal = 48.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge.bubbleHeading(),
            fontSize = 20.sp, lineHeight = 24.sp, color = colors.onHero, textAlign = TextAlign.Center,
        )
    }
}

/** The viewport clips at the transparent bar. The curved top edge stays put as rows scroll past it. */
@Composable
private fun PlusPage(
    place: PlusPlace,
    scroll: ScrollState,
    viewportHeight: Int,
    titleHeight: Int,
    footerHeight: Int,
    intro: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = bubbleColors()
    val density = LocalDensity.current
    val barHeight = with(density) { titleHeight.toDp() }
    val bottomPadding = with(density) { footerHeight.toDp() }
    val panelShape = RoundedCornerShape(topStart = 27.dp, topEnd = 27.dp)
    val horizontal = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    val column = Modifier.widthIn(max = maxPanelWidth).fillMaxWidth().padding(horizontal = 16.dp)
    Layout(
        modifier = Modifier.fillMaxSize()
            .padding(top = barHeight)
            .clip(panelShape)
            .testTag("plusScroll")
            .verticalScroll(scroll),
        content = {
            PlusIllustration(place, Modifier.graphicsLayer {
                val progress = (scroll.value / (size.height - 26.dp.toPx()).coerceAtLeast(1f)).coerceIn(0f, 1f)
                translationY = scroll.value - progress * 14.dp.toPx()
                alpha = 1f - progress * progress * progress
            })
            Box(
                Modifier.fillMaxWidth()
                    .background(colors.background, panelShape)
                    .windowInsetsPadding(horizontal),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(column.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = intro)
            }
            Box(
                Modifier.fillMaxWidth().background(colors.background).windowInsetsPadding(horizontal),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(column.padding(top = 10.dp, bottom = bottomPadding + 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
            }
        },
    ) { children, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val head = children[1].measure(loose)
        val free = viewportHeight - titleHeight - footerHeight - head.height
        // Keep visible rows even on small displays. At large text sizes the whole offer can scroll.
        val artHeight = (free * .51f).roundToInt().coerceIn(
            56.dp.roundToPx(), minOf(312.dp.roundToPx(), (constraints.maxWidth * .72f).roundToInt()).coerceAtLeast(56.dp.roundToPx()),
        )
        val overlap = 26.dp.roundToPx()
        val panelY = artHeight
        val art = children[0].measure(Constraints.fixed(constraints.maxWidth, artHeight + overlap))
        val body = children[2].measure(loose.copy(minHeight = (viewportHeight - titleHeight - head.height).coerceAtLeast(0)))
        val bottom = panelY + head.height + body.height
        layout(constraints.maxWidth, bottom) {
            art.placeRelative(0, 0)
            head.placeRelative(0, panelY)
            body.placeRelative(0, panelY + head.height)
        }
    }
}

@Composable
internal fun PlusHeadline(title: Int, detail: Int?) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(title), Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall, fontSize = 23.sp, lineHeight = 27.sp,
        )
        if (detail != null) {
            Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium, lineHeight = 19.sp, color = bubbleColors().muted)
        }
    }
}
