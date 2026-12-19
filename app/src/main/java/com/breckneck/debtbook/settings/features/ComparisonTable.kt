package com.breckneck.debtbook.settings.features

import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.openSettingsIntent

@Composable
internal fun ComparisonTable(
    app: ComparedApp?,
    sources: Boolean,
    onSelect: (ComparedApp?) -> Unit,
    onToggleSources: () -> Unit,
) {
    val colors = bubbleColors()
    val rows = remember(app) { comparisonRows(app) }
    val other = app?.title ?: stringResource(R.string.features_others)
    BubbleGroup {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // At larger font scales give the feature name its own line, keeping both values side by side.
            val stacked = maxWidth.value / LocalDensity.current.fontScale < 310f
            Column(Modifier.fillMaxWidth()) {
                ComparisonLine(stacked, stringResource(R.string.features_column), "Aftersum", header = true) {
                    AppPicker(app, other, onSelect)
                }
                AnimatedContent(
                    targetState = app,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(100)) },
                    label = "Compared app",
                ) { shown ->
                    val items = remember(shown) { comparisonRows(shown) }
                    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                        for (entry in items) {
                            HorizontalDivider(color = colors.border)
                            val label = stringResource(entry.feature.label)
                            val here = stringResource(entry.feature.inAftersum)
                            val there = entry.paidPlan ?: stringResource(R.string.features_free)
                            ComparisonLine(
                                stacked, label, here,
                                Modifier.clearAndSetSemantics {
                                    contentDescription = "$label. Aftersum — $here. ${entry.app.title} — $there."
                                },
                            ) {
                                if (shown == null) {
                                    Text(entry.app.title, color = colors.muted, fontSize = 12.sp,
                                        lineHeight = 15.sp, textAlign = TextAlign.Center)
                                }
                                Text(there, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
    }
    val action = if (sources) PlanAction.HIDE_SOURCES else PlanAction.SHOW_SOURCES
    Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.features_checked), Modifier.weight(1f), color = colors.muted,
            style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = planClick(action, onToggleSources), modifier = Modifier.planExposure(action)) {
            Text(stringResource(if (sources) R.string.features_hide else R.string.features_sources), color = colors.action)
        }
    }
    GuideDetails(sources) {
        val context = LocalContext.current
        Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
            Text(stringResource(app?.note ?: R.string.features_note_all), color = colors.muted,
                style = MaterialTheme.typography.bodyMedium)
            for (source in rows.map { it.app }.distinct()) {
                key(source) {
                    TextButton(
                        onClick = planClick(source.source) {
                            context.openSettingsIntent(Intent(Intent.ACTION_VIEW, source.url.toUri()))
                        },
                        modifier = Modifier.planExposure(source.source, sources),
                    ) {
                        Text(source.title, color = colors.action)
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp), tint = colors.action)
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparisonLine(
    stacked: Boolean,
    label: String,
    here: String,
    modifier: Modifier = Modifier,
    header: Boolean = false,
    other: @Composable ColumnScope.() -> Unit,
) {
    val colors = bubbleColors()
    val type = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.sp)
    Column(modifier.fillMaxWidth()) {
        if (stacked && !header) {
            Text(label, Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp),
                style = type, fontWeight = FontWeight.Medium)
        }
        ProvideTextStyle(type) {
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!stacked) {
                    Text(label, Modifier.weight(.41f).padding(start = 12.dp, end = 5.dp, top = 10.dp, bottom = 10.dp),
                        fontSize = if (header) 12.sp else 13.sp, color = if (header) colors.muted else colors.ink,
                        fontWeight = if (header) FontWeight.SemiBold else FontWeight.Medium)
                }
                Box(
                    Modifier.weight(if (stacked) 1f else .25f).fillMaxHeight()
                        .background(colors.mint.copy(alpha = .54f)).padding(horizontal = 3.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(here, fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
                        color = colors.action, textAlign = TextAlign.Center)
                }
                Column(
                    Modifier.weight(if (stacked) 1f else .34f)
                        .heightIn(min = if (stacked && !header) 40.dp else 50.dp)
                        .padding(horizontal = 3.dp, vertical = if (header) 0.dp else 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    content = other,
                )
            }
        }
    }
}

@Composable
private fun AppPicker(app: ComparedApp?, label: String, select: (ComparedApp?) -> Unit) {
    val colors = bubbleColors()
    var expanded by remember { mutableStateOf(false) }
    val choose = stringResource(R.string.features_choose)
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).planExposure(PlanAction.PICK_APP)
                .clickable(role = Role.Button, onClickLabel = choose,
                    onClick = planClick(PlanAction.PICK_APP) { expanded = true }),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(1f, fill = false), fontSize = 12.sp, lineHeight = 15.sp,
                textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, color = colors.action)
            Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(17.dp), tint = colors.action)
        }
        if (expanded) {
            PlanTracking(PlanScreen.FEATURE_APP_PICKER) {
                DropdownMenu(
                    expanded = true,
                    onDismissRequest = planClick(PlanAction.DISMISS) { expanded = false },
                    containerColor = colors.paper,
                ) {
                    for (item in listOf(null) + ComparedApp.entries) {
                        val action = item?.choose ?: PlanAction.COMPARE_ALL
                        DropdownMenuItem(
                            text = { Text(item?.title ?: stringResource(R.string.features_others), color = colors.ink) },
                            modifier = Modifier.planExposure(action).semantics { selected = app == item },
                            trailingIcon = { if (app == item) Icon(Icons.Outlined.Check, null, tint = colors.action) },
                            onClick = planClick(action) {
                                expanded = false
                                select(item)
                            },
                        )
                    }
                }
            }
        }
    }
}
