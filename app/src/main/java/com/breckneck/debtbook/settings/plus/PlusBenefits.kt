package com.breckneck.debtbook.settings.plus

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.subscription.PlusOffer
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleListRow
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.core.ui.theme.bubbleBadgeShape
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.main.SubscriptionTool

internal enum class PlusBenefit(
    @param:StringRes val title: Int,
    @param:StringRes val summary: Int,
    val icon: ImageVector,
    val preview: PlanAction,
    val place: PlusPlace? = null,
) {
    CHECKS(R.string.loan_checks, R.string.plus_row_checks, SubscriptionTool.CHECKS.icon,
        PlanAction.PREVIEW_CHECKS, PlusPlace.CHECKS),
    COMPARISON(R.string.finance_comparison_title, R.string.plus_row_comparison, SubscriptionTool.COMPARISON.icon,
        PlanAction.PREVIEW_COMPARISON, PlusPlace.COMPARISON),
    PURCHASE(R.string.purchase_check, R.string.plus_row_purchase, SubscriptionTool.PURCHASE.icon,
        PlanAction.PREVIEW_PURCHASE, PlusPlace.PURCHASE),
    LIMITS(R.string.limits_title, R.string.plus_row_limits, SubscriptionTool.LIMITS.icon,
        PlanAction.PREVIEW_LIMITS, PlusPlace.LIMITS),
    ORDERS(R.string.plus_feature_orders, R.string.plus_row_orders, SubscriptionTool.ORDERS.icon,
        PlanAction.PREVIEW_ORDERS, PlusPlace.ORDERS),
    SPLIT(R.string.plus_feature_split, R.string.plus_row_split, SubscriptionTool.SPLIT.icon,
        PlanAction.PREVIEW_SPLIT, PlusPlace.SPLIT),
    WEEKLY(R.string.weekly_title, R.string.plus_row_weekly, Icons.Outlined.DateRange,
        PlanAction.PREVIEW_WEEKLY, PlusPlace.WEEKLY),
    ADS(R.string.plus_feature_ads, R.string.plus_row_ads, Icons.Outlined.Block, PlanAction.PREVIEW_ADS),
    DEVICES(R.string.plus_feature_devices, R.string.plus_row_devices, Icons.Outlined.Devices, PlanAction.PREVIEW_DEVICES),
    OFFLINE(R.string.plus_feature_offline, R.string.plus_row_offline, Icons.Outlined.WifiOff, PlanAction.PREVIEW_OFFLINE),
}

@Composable
internal fun PlusBenefits(
    place: PlusPlace,
    selection: PlusSelection?,
    busy: Boolean,
    buy: ((PlusOffer, PlanEvents?) -> Unit)?,
) {
    val colors = bubbleColors()
    var selected by rememberSaveable(place) { mutableStateOf<PlusBenefit?>(null) }
    val features = remember(place) {
        val first = if (place == PlusPlace.OVERVIEW) PlusPlace.CHECKS else place
        PlusBenefit.entries.sortedByDescending { it.place == first }
    }
    BubbleGroup {
        features.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = 64.dp), color = colors.border)
            BubbleListRow(
                modifier = Modifier.testTag("plus-" + item.preview.name.lowercase())
                    .planExposure(item.preview)
                    .clickable(
                        role = Role.Button, onClickLabel = stringResource(R.string.plus_see_example),
                        onClick = planClick(item.preview) { selected = item },
                    ).padding(vertical = 11.dp, horizontal = 14.dp),
                spacing = 12.dp,
                leading = { FeatureBadge(item) },
                trailing = {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), tint = colors.muted)
                },
            ) {
                Text(stringResource(item.title), style = MaterialTheme.typography.bodyLarge.bubbleHeading())
                Text(
                    stringResource(item.summary), style = MaterialTheme.typography.bodyMedium,
                    lineHeight = 18.sp, color = colors.muted,
                )
            }
        }
    }
    selected?.let { item ->
        CompositionLocalProvider(LocalPlanViewport provides null) {
            PlusExampleSheet(features, item, place, selection, busy, buy) { selected = null }
        }
    }
}

@Composable
private fun FeatureBadge(item: PlusBenefit) {
    val (start, end) = when (item) {
        PlusBenefit.CHECKS -> 0xFF40BC87 to 0xFF198864
        PlusBenefit.COMPARISON -> 0xFF669DFD to 0xFF476CDA
        PlusBenefit.PURCHASE -> 0xFFB089F4 to 0xFF7950CF
        PlusBenefit.LIMITS -> 0xFFFFA557 to 0xFFE97839
        PlusBenefit.ORDERS -> 0xFF46B9C7 to 0xFF2287A5
        PlusBenefit.SPLIT -> 0xFFF580A8 to 0xFFD44878
        PlusBenefit.WEEKLY -> 0xFF769CF1 to 0xFF5161B6
        PlusBenefit.ADS -> 0xFF50B98D to 0xFF187956
        PlusBenefit.DEVICES -> 0xFF7E96B4 to 0xFF486284
        PlusBenefit.OFFLINE -> 0xFF859C9F to 0xFF446460
    }
    val fill = Brush.linearGradient(listOf(Color(start), Color(end)))
    Box(Modifier.size(38.dp).background(fill, bubbleBadgeShape), contentAlignment = Alignment.Center) {
        Icon(item.icon, null, Modifier.size(22.dp), tint = Color.White)
    }
}
