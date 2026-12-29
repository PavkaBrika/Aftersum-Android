package com.breckneck.debtbook.finance.main

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleBadgeShape
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.finance.*
import com.breckneck.deptbook.domain.model.FinanceCategory
import java.math.BigDecimal
import java.text.NumberFormat

@Composable
internal fun RingMarkers(
    layout: AnalyticsRingLayout,
    expanded: Boolean,
    selected: CategoryTotal?,
    total: BigDecimal,
    percent: NumberFormat,
    currency: String,
    tracking: FinanceTracking,
    onGroup: (Boolean, EntryAction) -> Unit,
    onPick: (CategoryTotal) -> Unit,
    onCategory: (FinanceCategory) -> Unit,
) {
    val colors = bubbleColors()
    val size = layout.small.size
    val share = percent.chartShare(layout.smallTotal, total)
    if (layout.grouped && !expanded) {
        val action = EntryAction.EXPAND_CATEGORIES_BUTTON
        val interactions = rememberButtonInteractions()
        val more = pluralStringResource(R.plurals.finance_chart_more, size, size)
        Row(
            Modifier.testTag("financeSmallGroup").then(tracking.visible(action))
                .buttonPressScale(interactions)
                .shadow(1.dp, RoundedCornerShape(17.dp)).background(colors.paper)
                .clickable(interactions, ripple(), role = Role.Button) { onGroup(true, action) }
                .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (LocalDensity.current.fontScale <= 1.15f) {
                Row(Modifier.padding(end = 3.dp), horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                        layout.small.take(3).forEach {
                            CategoryBadge(it.category, Modifier.size(27.dp)
                                .border(1.5.dp, colors.paper, bubbleBadgeShape).clearAndSetSemantics {})
                        }
                    }
                }
            }
            Text(
                buildAnnotatedString {
                    append(more)
                    append(" · ")
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(share) }
                },
                Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, color = colors.ink,
                autoSize = MaxFirstTextAutoSize(11.sp, 14.sp), maxLines = 2,
            )
            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(18.dp), tint = colors.muted)
        }
        return
    }
    val surface = if (expanded) Modifier.clip(RoundedCornerShape(20.dp))
        .background(colors.paper).padding(horizontal = 8.dp).padding(bottom = 9.dp) else Modifier.padding(top = 2.dp)
    val groupName = stringResource(R.string.finance_chart_small)
    Column(
        Modifier.widthIn(max = 400.dp).fillMaxWidth().then(surface)
            .semantics { isTraversalGroup = true; contentDescription = groupName },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (expanded) {
            val action = EntryAction.COLLAPSE_CATEGORIES_HEADER
            Row(
                Modifier.fillMaxWidth().testTag("financeSmallGroup").then(tracking.visible(action))
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { onGroup(false, action) }
                    .heightIn(min = 49.dp).padding(start = 7.dp, end = 5.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(pluralStringResource(R.plurals.finance_chart_categories, size, size),
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.bubbleHeading(), color = colors.ink,
                    autoSize = MaxFirstTextAutoSize(11.sp, 16.sp), maxLines = 2)
                Text(layout.smallTotal.financeMoney(currency) + " · " + share,
                    Modifier.widthIn(max = 155.dp), style = MaterialTheme.typography.labelMedium,
                    maxLines = 2, color = colors.muted, autoSize = MaxFirstTextAutoSize(9.sp, 13.sp))
                Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.finance_chart_collapse),
                    Modifier.size(21.dp), tint = colors.action)
            }
        }
        // Use the report's own scrolling surface. A larger system font can reduce the number of columns.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val gap = if (expanded) 0.dp else 5.dp
            val columns = ((maxWidth + gap) / (52.dp * scale + gap)).toInt().coerceIn(1, 5)
            val cell = if (expanded) maxWidth / columns else minOf((maxWidth + gap) / columns - gap, 56.dp * scale)
            val alignment = if (expanded) Arrangement.Start else Arrangement.spacedBy(gap, Alignment.CenterHorizontally)
            val shape = RoundedCornerShape(if (expanded) 13.dp else 15.dp)
            val contentSpacing = Arrangement.spacedBy(if (expanded) 4.dp else 3.dp, Alignment.CenterVertically)
            val fillWeight = if (expanded) .21f else .25f
            val strokeWeight = if (expanded) .62f else .55f
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                layout.small.chunked(columns).forEach { line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = alignment) {
                        line.forEach { row ->
                            val chosen = row == selected
                            val tile = row.category.badgeColor
                            val background by animateColorAsState(
                                if (chosen) lerp(colors.paper, tile, fillWeight) else Color.Transparent, label = "Marker fill",
                            )
                            val outline by animateColorAsState(
                                if (chosen) lerp(colors.ink, tile, strokeWeight) else Color.Transparent, label = "Marker outline",
                            )
                            val action = chartCategoryAction(marker = true, selected = chosen)
                            val name = row.category.localizedName()
                            val value = percent.chartShare(row.amount, total)
                            val interactions = rememberButtonInteractions()
                            Column(
                                Modifier.width(cell).heightIn(min = if (expanded) 57.dp else 55.dp)
                                    .testTag("financeMarker-" + row.category.id).then(tracking.visible(action))
                                    .buttonPressScale(interactions).clip(shape).background(background)
                                    .border(1.5.dp, outline, shape)
                                    .selectable(chosen, interactions, ripple(), role = Role.Button) { onPick(row) }
                                    .semantics { contentDescription = name }
                                    .padding(vertical = 3.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = contentSpacing,
                            ) {
                                CategoryBadge(row.category, Modifier.size(if (expanded) 30.dp else 27.dp).clearAndSetSemantics {})
                                Text(value, style = MaterialTheme.typography.labelMedium, color = colors.ink,
                                    maxLines = 1, autoSize = MaxFirstTextAutoSize(9.sp, 12.sp),
                                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }
    if (expanded) {
        Spacer(Modifier.height(8.dp))
        BubbleGroupedRow(0, 1) {
            AnimatedContent(selected, label = "Selected category") { row ->
                if (row == null) {
                    val action = EntryAction.COLLAPSE_CATEGORIES_BUTTON
                    Row(
                        Modifier.fillMaxWidth().then(tracking.visible(action, selected == null))
                            .clickable(role = Role.Button) { onGroup(false, action) }
                            .heightIn(min = 48.dp).padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp), tint = colors.action)
                        Text(stringResource(R.string.finance_chart_all), color = colors.action, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    val action = EntryAction.CHART_CATEGORY_HISTORY
                    BubbleListRow(
                        Modifier.testTag("financeGroupHistory").then(tracking.visible(action, selected == row))
                            .clickable {
                                tracking.pressed(action)
                                onCategory(row.category)
                            }.padding(horizontal = 12.dp, vertical = 8.dp),
                        leading = { CategoryBadge(row.category) },
                        trailing = {
                            Text(row.amount.financeMoney(currency), Modifier.widthIn(max = 130.dp), maxLines = 1,
                                autoSize = MaxFirstTextAutoSize(8.sp, 16.sp), fontWeight = FontWeight.SemiBold)
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = colors.muted)
                        },
                    ) {
                        Text(row.category.localizedName(), fontWeight = FontWeight.Medium)
                        Text(pluralStringResource(R.plurals.finance_chart_operations, row.operationCount, row.operationCount),
                            style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    }
                }
            }
        }
    }
}
