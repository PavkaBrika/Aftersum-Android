package com.breckneck.debtbook.settings.plus

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.subscription.PlusOffer
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import kotlinx.coroutines.launch

@Composable
internal fun PlusExampleSheet(
    features: List<PlusBenefit>,
    initial: PlusBenefit,
    place: PlusPlace,
    selection: PlusSelection?,
    busy: Boolean,
    buy: ((PlusOffer, PlanEvents?) -> Unit)?,
    dismiss: () -> Unit,
) {
    val pager = rememberPagerState(features.indexOf(initial)) { features.size }
    val index = pager.settledPage
    val item = features[index]
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val data = remember(context, configuration) { PlusStoryData(context) }
    val resources = LocalResources.current
    val copies = remember(features, data, resources) { features.map { data.copyFor(resources, it) } }
    val readOnly = buy == null
    val screen = if (readOnly) PlanScreen.PLUS_PREVIEW_EXAMPLE else PlanScreen.PLUS_EXAMPLE
    val scope = rememberCoroutineScope()
    val animations = context.screenAnimationsEnabled()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val moving = LocalRouteActive.current && lifecycle == Lifecycle.State.RESUMED && animations
    val progress = key(item) { rememberStoryProgress(copies[index].middle != null, moving) }
    val previousLabel = stringResource(R.string.plus_previous_example)
    val nextLabel = stringResource(R.string.plus_next_example)
    val scroll = rememberScrollState()
    var purchasing by remember { mutableStateOf(false) }

    fun turn(direction: Int): Boolean {
        val next = pager.settledPage + direction
        if (next !in features.indices || pager.isScrollInProgress) return false
        scope.launch { if (animations) pager.animateScrollToPage(next) else pager.scrollToPage(next) }
        return true
    }

    PlanTracking(screen, place, feature = item.preview) {
        val events = LocalPlanEvents.current
        var prior by remember { mutableIntStateOf(index) }
        val lastEvents = remember { mutableStateOf<PlanEvents?>(null) }
        LaunchedEffect(index, events) {
            if (prior != index) {
                lastEvents.value?.press(if (index > prior) PlanAction.NEXT_EXAMPLE else PlanAction.PREVIOUS_EXAMPLE)
                prior = index
                scroll.scrollTo(0)
            }
            lastEvents.value = events
            if (index > 0) events?.visible(PlanAction.PREVIOUS_EXAMPLE)
            if (index < features.lastIndex) events?.visible(PlanAction.NEXT_EXAMPLE)
        }
        BubbleBottomSheet(
            onDismiss = {
                if (!purchasing) events?.press(PlanAction.CLOSE)
                dismiss()
            },
            modifier = Modifier.testTag("plusExample"),
            scrollState = null,
        ) { enabled, close ->
            val full = LocalFullHeightSheet.current
            val colors = bubbleColors()
            val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
            val maxArtWidth = when {
                windowHeight <= 650.dp -> 258.dp
                windowHeight <= 740.dp -> 310.dp
                else -> 346.dp
            }
            BubbleSheetLayout(
                verticalPadding = 0.dp, horizontalPadding = 0.dp, gap = 0.dp,
                header = {
                    Row(
                        Modifier.fillMaxWidth().background(colors.hero)
                            .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(stringResource(item.title),
                            Modifier.weight(1f).semantics { heading(); liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.titleLarge.bubbleHeading(),
                            fontSize = 19.sp, lineHeight = 23.sp, color = colors.onHero)
                        if (moving) StoryRing(progress)
                        BubbleIconButton(
                            close, Modifier.testTag("exampleClose").planExposure(PlanAction.CLOSE, enabled),
                            enabled, diameter = 42.dp, containerColor = colors.heroBorder,
                        ) {
                            Icon(Icons.Outlined.Close, stringResource(R.string.cancel), Modifier.size(21.dp), tint = colors.onHero)
                        }
                    }
                },
                footer = {
                    Column(
                        Modifier.fillMaxWidth().drawWithCache {
                            // A full-height page scrolls under the footer. Fade before the dots,
                            // keeping the outer edges of the button and navigation bar translucent.
                            val paper = colors.background
                            val fade = 16.dp.toPx()
                            val shade = Brush.verticalGradient(
                                0f to paper.copy(alpha = 0f), .42f to paper, .79f to paper,
                                1f to paper.copy(alpha = 0f), startY = -fade, endY = 38.dp.toPx(),
                            )
                            onDrawBehind {
                                if (full) drawRect(shade, Offset(0f, -fade), Size(size.width, 38.dp.toPx() + fade))
                            }
                        }.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            for (dot in features.indices) {
                                val width by animateDpAsState(if (dot == index) 18.dp else 6.dp, label = "Current example")
                                val color by animateColorAsState(if (dot == index) colors.action else colors.muted.copy(.33f),
                                    label = "Example indicator")
                                Box(Modifier.size(width, 6.dp).background(color, CircleShape))
                            }
                        }
                        if (selection != null) {
                            Spacer(Modifier.height(16.dp))
                            val checkout = buy?.let { callback ->
                                { offer: PlusOffer, source: PlanEvents? ->
                                    purchasing = true
                                    callback(offer, source)
                                    close()
                                }
                            }
                            PlusPayment(selection, busy || !enabled, checkout, Modifier.fillMaxWidth(), fromExample = true)
                        }
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxWidth().verticalScroll(scroll, enabled = full).padding(padding)) {
                    HorizontalPager(
                        state = pager,
                        modifier = Modifier.fillMaxWidth().testTag("plusExamples")
                            .semantics {
                                customActions = buildList {
                                    if (index > 0) add(CustomAccessibilityAction(previousLabel) { turn(-1) })
                                    if (index < features.lastIndex) add(CustomAccessibilityAction(nextLabel) { turn(1) })
                                }
                            }
                            .pointerInput(pager, animations) {
                                detectTapGestures { point ->
                                    when {
                                        point.x < size.width * .31f -> turn(-1)
                                        point.x > size.width * .69f -> turn(1)
                                    }
                                }
                            },
                        verticalAlignment = Alignment.Top,
                        key = { features[it].name },
                    ) { page ->
                        val copy = copies[page]
                        val clock = if (page == index) progress else remember { mutableFloatStateOf(0f) }
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            StoryAnimation(features[page], data, copy, clock, maxArtWidth)
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 15.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(copy.headline, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.titleLarge.bubbleHeading(),
                                    fontSize = 21.sp, lineHeight = 25.sp)
                                Text(copy.detail, Modifier.fillMaxWidth().clearAndSetSemantics {
                                    contentDescription = copy.detail + " " + copy.before + ". " + copy.result + "."
                                }, color = colors.muted, textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontSize = 15.sp, lineHeight = 21.sp, minLines = 3)
                            }
                        }
                    }
                }
            }
        }
    }
}
