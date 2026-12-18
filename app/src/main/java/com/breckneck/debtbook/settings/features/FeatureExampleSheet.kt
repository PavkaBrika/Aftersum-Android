package com.breckneck.debtbook.settings.features

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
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
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.settings.plus.*
import kotlinx.coroutines.launch

@Composable
internal fun FeatureExampleSheet(
    initial: AftersumTool,
    dismiss: () -> Unit,
    open: (AftersumTool) -> Unit,
) {
    val tools = AftersumTool.entries
    val pager = rememberPagerState(initial.ordinal) { tools.size }
    val index = pager.settledPage
    val tool = tools[index]
    val context = LocalContext.current
    val data = remember(context, LocalConfiguration.current) { PlusStoryData(context) }
    val resources = LocalResources.current
    val stories = remember(data, resources) {
        tools.map { data.copyFor(resources, it.example).copy(detail = resources.getString(it.detail)) }
    }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val motion = context.screenAnimationsEnabled()
    val playing = motion && LocalRouteActive.current && lifecycle == Lifecycle.State.RESUMED
    val progress = key(index) { rememberStoryProgress(stories[index].middle != null, playing) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var launch by remember { mutableStateOf<AftersumTool?>(null) }
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val maxArt = (height * .4f).coerceIn(200.dp, 346.dp)
    val colors = bubbleColors()

    fun turn(to: Int) {
        if (to !in tools.indices || pager.isScrollInProgress) return
        scope.launch { if (motion) pager.animateScrollToPage(to) else pager.scrollToPage(to) }
    }

    PlanTracking(PlanScreen.FEATURE_EXAMPLE, feature = tool.example.preview) {
        val events = LocalPlanEvents.current
        var previous by remember { mutableIntStateOf(index) }
        var source by remember { mutableStateOf<PlanEvents?>(null) }
        LaunchedEffect(index, events) {
            // Count a completed change just once, whether it came from an arrow or a swipe.
            if (index != previous) {
                source?.press(if (index > previous) PlanAction.NEXT_EXAMPLE else PlanAction.PREVIOUS_EXAMPLE)
                previous = index
                scroll.scrollTo(0)
            }
            source = events
        }
        BubbleBottomSheet(
            modifier = Modifier.testTag("featureExample"),
            scrollState = null,
            onDismiss = {
                val target = launch
                dismiss()
                if (target == null) events?.press(PlanAction.CLOSE) else open(target)
            },
        ) { enabled, close ->
            val full = LocalFullHeightSheet.current
            val ready = enabled && !pager.isScrollInProgress
            BubbleSheetLayout(
                verticalPadding = 0.dp, horizontalPadding = 0.dp, gap = 0.dp,
                header = {
                    Row(
                        Modifier.fillMaxWidth().background(colors.hero).padding(start = 20.dp, end = 10.dp, top = 8.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(stringResource(tool.example.title),
                            Modifier.weight(1f).semantics { heading(); liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.titleLarge.bubbleHeading(),
                            fontSize = 19.sp, lineHeight = 23.sp, color = colors.onHero)
                        if (playing) StoryRing(progress)
                        BubbleIconButton(close, Modifier.planExposure(PlanAction.CLOSE, enabled),
                            enabled, diameter = 42.dp, containerColor = colors.heroBorder) {
                            Icon(Icons.Outlined.Close, stringResource(R.string.cancel), tint = colors.onHero)
                        }
                    }
                },
                footer = {
                    Column(
                        Modifier.fillMaxWidth().background(colors.background).padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton({ turn(index - 1) }, Modifier.planExposure(PlanAction.PREVIOUS_EXAMPLE, ready && index > 0),
                                enabled = ready && index > 0) {
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.plus_previous_example))
                            }
                            for (dot in tools.indices) {
                                Box(Modifier.size(if (index == dot) 18.dp else 6.dp, 6.dp)
                                    .background(if (index == dot) colors.action else colors.muted.copy(.33f), CircleShape))
                            }
                            IconButton({ turn(index + 1) }, Modifier.planExposure(PlanAction.NEXT_EXAMPLE, ready && index < tools.lastIndex),
                                enabled = ready && index < tools.lastIndex) {
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.plus_next_example))
                            }
                        }
                        BubbleButton(
                            planClick(tool.action) { launch = tool; close() },
                            Modifier.fillMaxWidth().testTag("featureLaunch").planExposure(tool.action, ready), enabled = ready,
                        ) { Text(stringResource(tool.launch), textAlign = TextAlign.Center) }
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxWidth().verticalScroll(scroll, enabled = full).padding(padding)) {
                    HorizontalPager(
                        state = pager, modifier = Modifier.fillMaxWidth().testTag("featurePages"),
                        verticalAlignment = Alignment.Top, userScrollEnabled = enabled,
                    ) { page ->
                        val copy = stories[page]
                        val clock = if (page == index) progress else remember { mutableFloatStateOf(0f) }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            StoryAnimation(tools[page].example, data, copy, clock, maxArt)
                            Text(copy.headline, Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
                                style = MaterialTheme.typography.titleLarge.bubbleHeading(), textAlign = TextAlign.Center,
                                fontSize = 21.sp, lineHeight = 25.sp)
                            Text(copy.detail, Modifier.padding(horizontal = 20.dp, vertical = 10.dp).clearAndSetSemantics {
                                contentDescription = copy.detail + " " + copy.before + ". " + copy.result + "."
                            }, color = colors.muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                                fontSize = 15.sp, lineHeight = 21.sp, minLines = 3)
                        }
                    }
                }
            }
        }
    }
}
