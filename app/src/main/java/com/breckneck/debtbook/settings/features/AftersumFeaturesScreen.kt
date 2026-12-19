package com.breckneck.debtbook.settings.features

import androidx.annotation.StringRes
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleBadgeShape
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.settings.plus.GuideIllustration
import com.breckneck.debtbook.settings.plus.PlusBenefit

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

private enum class GuideTab(@param:StringRes val label: Int, val action: PlanAction) {
    EXAMPLES(R.string.features_examples, PlanAction.SHOW_EXAMPLES),
    COMPARISON(R.string.features_compare, PlanAction.SHOW_COMPARISON),
}

@Composable
internal fun AftersumFeaturesScreen(
    currency: String,
    onBack: () -> Unit,
    chooseCurrency: () -> Unit,
    open: (AftersumTool) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(GuideTab.COMPARISON) }
    var app by rememberSaveable { mutableStateOf<ComparedApp?>(null) }
    var sources by rememberSaveable { mutableStateOf(false) }
    var example by rememberSaveable { mutableStateOf<AftersumTool?>(null) }
    val colors = bubbleColors()
    val safe = WindowInsets.safeDrawing
    val horizontal = safe.only(WindowInsetsSides.Horizontal)

    Surface(Modifier.fillMaxSize(), color = colors.hero, contentColor = colors.ink) {
        Column(Modifier.windowInsetsPadding(safe.only(WindowInsetsSides.Top))) {
            Box(Modifier.zIndex(1f).fillMaxWidth().windowInsetsPadding(horizontal)
                .padding(horizontal = 10.dp, vertical = 3.dp)) {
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
                Text(
                    stringResource(R.string.features_heading),
                    Modifier.fillMaxWidth().semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall.bubbleHeading(),
                    fontSize = 24.sp, lineHeight = 27.sp, textAlign = TextAlign.Center,
                )
                val events = LocalPlanEvents.current
                BubbleDirectionTabs(
                    directions = GuideTab.entries, selected = tab, indicatorColor = colors.paper, enabled = true,
                    modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
                    onSelect = { selected ->
                        events?.press(selected.action)
                        tab = selected
                    },
                ) { page, selected ->
                    Text(
                        stringResource(page.label), Modifier.planExposure(page.action).padding(4.dp),
                        style = MaterialTheme.typography.titleSmall.bubbleHeading(),
                        textAlign = TextAlign.Center, color = if (selected) colors.ink else colors.muted,
                    )
                }
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(100)) },
                    label = "Feature section",
                ) { page ->
                    Column {
                        when (page) {
                            GuideTab.COMPARISON -> ComparisonTable(app, sources, { app = it }, { sources = !sources })
                            GuideTab.EXAMPLES -> {
                                PlanCurrencyRow(currency, chooseCurrency) {
                                    Text(stringResource(R.string.features_currency), color = colors.muted,
                                        style = MaterialTheme.typography.bodyMedium)
                                }
                                BubbleGroup {
                                    AftersumTool.entries.forEachIndexed { index, tool ->
                                        if (index > 0) HorizontalDivider(Modifier.padding(start = 58.dp), color = colors.border)
                                        ToolRow(tool) { example = tool }
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                            }
                        }
                    }
                }
                Text(stringResource(R.string.features_ads), Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall, color = colors.muted, textAlign = TextAlign.Center)
            }
        }
    }
    example?.let { initial ->
        FeatureExampleSheet(initial, dismiss = { example = null }, open = open)
    }
}

@Composable
private fun GuidePage(content: @Composable ColumnScope.() -> Unit) {
    val colors = bubbleColors()
    val shape = RoundedCornerShape(topStart = 27.dp, topEnd = 27.dp)
    val safe = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    val scroll = rememberScrollState()
    val motion = LocalContext.current.screenAnimationsEnabled()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val artHeight = minOf(108.dp, maxHeight / 6)
        val minBody = maxHeight - artHeight
        // Only the body clips to the scroll viewport. The illustration can pass behind the title.
        GuideIllustration(Modifier.fillMaxWidth().height(artHeight + 26.dp).graphicsLayer {
            val distance = scroll.value.toFloat()
            translationY = -distance * if (motion) .55f else 1f
            val progress = (distance / artHeight.toPx().coerceAtLeast(1f)).coerceIn(0f, 1f)
            alpha = (1f - progress) * (1f - progress)
        })
        Box(Modifier.fillMaxWidth().clip(shape).testTag("featuresScroll").verticalScroll(scroll)) {
            Box(
                Modifier.padding(top = artHeight).fillMaxWidth().heightIn(min = minBody)
                    .background(colors.background, shape).windowInsetsPadding(safe),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 14.dp, vertical = 16.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
internal fun GuideDetails(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible,
        enter = fadeIn(tween(180)) + scaleIn(initialScale = .97f) + expandVertically(expandFrom = Alignment.Top),
        exit = fadeOut(tween(120)) + scaleOut(targetScale = .97f) + shrinkVertically(shrinkTowards = Alignment.Top),
    ) { content() }
}

@Composable
private fun ToolRow(tool: AftersumTool, preview: () -> Unit) {
    val colors = bubbleColors()
    val item = tool.example
    val title = stringResource(item.title)
    BubbleListRow(
        modifier = Modifier.testTag("features-" + item.preview.name.lowercase())
            .planExposure(item.preview)
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.features_example, title),
                onClick = planClick(item.preview, preview),
            )
            .padding(horizontal = 12.dp, vertical = 11.dp),
        spacing = 12.dp,
        leading = {
            val fill = Brush.linearGradient(listOf(lerp(tool.tint, Color.White, .23f), tool.tint))
            Box(Modifier.size(34.dp).background(fill, bubbleBadgeShape), contentAlignment = Alignment.Center) {
                Icon(item.icon, null, Modifier.size(21.dp), tint = Color.White)
            }
        },
        trailing = {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = colors.muted)
        },
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall.bubbleHeading())
    }
}
