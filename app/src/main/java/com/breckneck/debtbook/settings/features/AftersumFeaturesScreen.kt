package com.breckneck.debtbook.settings.features

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleBadgeShape
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.settings.plus.PlusBenefit
import com.breckneck.debtbook.settings.plus.PlusIllustration

/** Explicit allowlist of ledger tools. Account benefits have no place in the guide. */
internal enum class AftersumTool(
    val example: PlusBenefit,
    val action: PlanAction,
    @param:StringRes val detail: Int,
    @param:StringRes val launch: Int,
    val tint: Color,
) {
    CHECKS(PlusBenefit.CHECKS, PlanAction.OPEN_CHECKS, R.string.features_checks, R.string.features_open_checks, Color(0xFF198864)),
    COMPARISON(PlusBenefit.COMPARISON, PlanAction.OPEN_COMPARISON, R.string.features_month, R.string.features_open_month, Color(0xFF476CDA)),
    PURCHASE(PlusBenefit.PURCHASE, PlanAction.OPEN_PURCHASE, R.string.features_purchase, R.string.features_open_purchase, Color(0xFF7950CF)),
    LIMITS(PlusBenefit.LIMITS, PlanAction.OPEN_LIMITS, R.string.features_limits, R.string.features_open_limits, Color(0xFFE97839)),
    ORDERS(PlusBenefit.ORDERS, PlanAction.OPEN_ORDERS, R.string.features_orders, R.string.features_open_orders, Color(0xFF2287A5)),
    SPLIT(PlusBenefit.SPLIT, PlanAction.OPEN_SPLIT, R.string.features_split, R.string.features_open_split, Color(0xFFD44878)),
    WEEKLY(PlusBenefit.WEEKLY, PlanAction.OPEN_WEEK, R.string.features_week, R.string.features_open_week, Color(0xFF5161B6)),
}

@Composable
internal fun AftersumFeaturesScreen(
    currency: String,
    onBack: () -> Unit,
    chooseCurrency: () -> Unit,
    open: (AftersumTool) -> Unit,
) {
    var example by rememberSaveable { mutableStateOf<AftersumTool?>(null) }
    val colors = bubbleColors()
    val safe = WindowInsets.safeDrawing
    val horizontal = safe.only(WindowInsetsSides.Horizontal)

    Surface(Modifier.fillMaxSize(), color = colors.hero, contentColor = colors.ink) {
        Column(Modifier.windowInsetsPadding(safe.only(WindowInsetsSides.Top))) {
            Box(Modifier.fillMaxWidth().windowInsetsPadding(horizontal).padding(horizontal = 10.dp, vertical = 3.dp)) {
                BubbleIconButton(
                    planClick(PlanAction.BACK, onBack),
                    Modifier.align(Alignment.CenterStart).planExposure(PlanAction.BACK),
                    diameter = 40.dp, containerColor = colors.onHero.copy(alpha = .10f),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), tint = colors.onHero)
                }
                Text(
                    stringResource(R.string.features_title),
                    Modifier.align(Alignment.Center).padding(horizontal = 48.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge.bubbleHeading(),
                    fontSize = 20.sp, lineHeight = 24.sp, color = colors.onHero, textAlign = TextAlign.Center,
                )
            }
            GuidePage {
                Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                    PlanCurrencyRow(currency, chooseCurrency) {
                        Text(stringResource(R.string.features_heading), style = MaterialTheme.typography.titleLarge.bubbleHeading(),
                            fontSize = 20.sp, lineHeight = 24.sp, modifier = Modifier.semantics { heading() })
                    }
                    BubbleGroup {
                        AftersumTool.entries.forEachIndexed { index, tool ->
                            if (index > 0) HorizontalDivider(Modifier.padding(start = 64.dp), color = colors.border)
                            ToolRow(tool, open = { open(tool) }, preview = { example = tool })
                        }
                    }
                }
            }
        }
    }
    example?.let { initial ->
        FeatureExampleSheet(initial, dismiss = { example = null }, open = open)
    }
}

/** Keep every tool visible when the list fits. At large text sizes the whole page scrolls. */
@Composable
private fun GuidePage(content: @Composable () -> Unit) {
    val colors = bubbleColors()
    val shape = RoundedCornerShape(topStart = 27.dp, topEnd = 27.dp)
    val safe = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    val scroll = rememberScrollState()
    val motion = LocalContext.current.screenAnimationsEnabled()
    BoxWithConstraints(Modifier.fillMaxSize().clip(shape)) {
        val height = constraints.maxHeight
        Layout(
            modifier = Modifier.fillMaxWidth().testTag("featuresScroll").verticalScroll(scroll),
            content = {
                PlusIllustration(PlusPlace.SETTINGS, Modifier.graphicsLayer {
                    if (motion) translationY = scroll.value * .45f
                })
                Box(
                    Modifier.fillMaxWidth().background(colors.background, shape).windowInsetsPadding(safe),
                    contentAlignment = Alignment.TopCenter,
                ) { content() }
            },
        ) { children, bounds ->
            val minHeight = minOf(116.dp.roundToPx(), height / 4)
            val maxHeight = minOf(256.dp.roundToPx(), bounds.maxWidth * 2 / 3).coerceAtLeast(minHeight)
            val body = children[1].measure(bounds.copy(minHeight = (height - maxHeight).coerceAtLeast(0)))
            val artHeight = (height - body.height).coerceIn(minHeight, maxHeight)
            val art = children[0].measure(Constraints.fixed(bounds.maxWidth, artHeight + 26.dp.roundToPx()))
            layout(bounds.maxWidth, artHeight + body.height) {
                art.placeRelative(0, 0)
                body.placeRelative(0, artHeight)
            }
        }
    }
}

@Composable
private fun ToolRow(tool: AftersumTool, open: () -> Unit, preview: () -> Unit) {
    val colors = bubbleColors()
    val item = tool.example
    val title = stringResource(item.title)
    BubbleListRow(
        modifier = Modifier.testTag("features-" + tool.action.name.lowercase())
            .planExposure(tool.action)
            .clickable(role = Role.Button, onClickLabel = stringResource(tool.launch), onClick = planClick(tool.action, open))
            .padding(start = 14.dp, end = 4.dp, top = 11.dp, bottom = 11.dp),
        spacing = 12.dp,
        leading = {
            val fill = Brush.linearGradient(listOf(lerp(tool.tint, Color.White, .23f), tool.tint))
            Box(Modifier.size(38.dp).background(fill, bubbleBadgeShape), contentAlignment = Alignment.Center) {
                Icon(item.icon, null, Modifier.size(22.dp), tint = Color.White)
            }
        },
        trailing = {
            IconButton(planClick(item.preview, preview), Modifier.testTag("features-" + item.preview.name.lowercase())
                .planExposure(item.preview)) {
                Icon(Icons.Outlined.PlayCircleOutline, stringResource(R.string.features_example, title),
                    Modifier.size(26.dp), tint = colors.action)
            }
        },
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge.bubbleHeading())
        Text(stringResource(item.summary), style = MaterialTheme.typography.bodyMedium, lineHeight = 18.sp, color = colors.muted)
    }
}
