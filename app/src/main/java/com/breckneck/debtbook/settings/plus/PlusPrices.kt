package com.breckneck.debtbook.settings.plus

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.subscription.*
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.bubbleSwitchColors
import com.breckneck.debtbook.core.ui.theme.bubbleAmount
import com.breckneck.debtbook.core.ui.theme.bubbleColors

/** One snapshot feeds both the scrolling terms and the pinned button. */
internal class PlusSelection(
    val status: PlusStatus,
    val offer: PlusOffer,
    val select: (PlusPlan) -> Unit,
    val consent: (Boolean) -> Unit,
) {
    val valid = status.prices[offer.plan] == offer.price && (!offer.recurring || status.recurringAllowed)
}

@Composable
internal fun rememberPlusSelection(status: PlusStatus): PlusSelection {
    val pending = status.pending
    var selected by rememberSaveable(pending?.number) { mutableStateOf(PlusPlan.MONTH) }
    val plan = pending?.plan ?: selected
    val cost = pending?.price ?: status.prices.getValue(plan)
    // Validate the restored consent against the actual price even after process death.
    val terms = "${plan.id}/$cost"
    var agreed by rememberSaveable(terms, status.recurringAllowed, pending?.number) { mutableStateOf<String?>(null) }
    val auto = pending?.recurring ?: (agreed == terms && status.recurringAllowed)
    return PlusSelection(
        status, PlusOffer(plan, cost, auto),
        select = { if (selected != it) { agreed = null; selected = it } },
        consent = { agreed = if (it) terms else null },
    )
}

@Composable
internal fun PlusPrices(selection: PlusSelection, busy: Boolean) {
    val status = selection.status
    val offer = selection.offer
    val colors = bubbleColors()
    if (status.pending == null) {
        val savings = status.prices.getValue(PlusPlan.MONTH) * 12 - status.prices.getValue(PlusPlan.YEAR)
        BubbleGroup {
            Column(Modifier.selectableGroup()) {
                for (option in PlusPlan.entries) {
                    val year = option == PlusPlan.YEAR
                    val chosen = option == offer.plan
                    val action = if (year) PlanAction.YEAR else PlanAction.MONTH
                    val tint by animateColorAsState(if (chosen) colors.action else colors.ink, label = "Plan price")
                    if (year) HorizontalDivider(Modifier.padding(start = 46.dp), color = colors.border)
                    Row(
                        Modifier.fillMaxWidth().testTag("plus-" + option.id).planExposure(action, !busy)
                            .selectable(chosen, enabled = !busy, role = Role.RadioButton,
                                onClick = planClick(action) { selection.select(option) })
                            .heightIn(min = 50.dp).padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        RadioButton(
                            chosen, onClick = null, enabled = !busy,
                            colors = RadioButtonDefaults.colors(selectedColor = colors.action, unselectedColor = colors.muted),
                        )
                        FlowRow(
                            Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(if (year) R.string.plus_year else R.string.plus_month),
                                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                            )
                            if (year && savings > 0) {
                                Text(
                                    stringResource(R.string.plus_savings, price(savings)),
                                    Modifier.background(colors.mint, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                    color = colors.onMint, fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                        Text(
                            price(status.prices.getValue(option)), color = tint,
                            style = MaterialTheme.typography.titleLarge.bubbleAmount(), fontSize = 19.sp,
                        )
                    }
                }
            }
            if (status.recurringAllowed) {
                HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = colors.border)
                val events = LocalPlanEvents.current
                val action = if (offer.recurring) PlanAction.AUTO_RENEW_OFF else PlanAction.AUTO_RENEW_ON
                Row(
                    Modifier.fillMaxWidth().testTag("plusRenewal").planExposure(action, !busy)
                        .toggleable(offer.recurring, enabled = !busy, role = Role.Switch) {
                            events?.press(action)
                            selection.consent(it)
                        }.heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.plus_auto), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(if (offer.plan == PlusPlan.YEAR) R.string.plus_auto_year else R.string.plus_auto_month,
                                price(offer.price)),
                            color = colors.muted, style = MaterialTheme.typography.bodySmall, fontSize = 13.sp,
                        )
                    }
                    Switch(
                        checked = offer.recurring, onCheckedChange = null,
                        enabled = !busy, colors = bubbleSwitchColors(),
                    )
                }
            }
        }
    } else {
        Text(
            stringResource(if (offer.plan == PlusPlan.YEAR) R.string.plus_year else R.string.plus_month) +
                " · " + price(offer.price),
            style = MaterialTheme.typography.titleMedium,
        )
    }
    if (!selection.valid) Text(stringResource(R.string.plus_changed), color = colors.danger)
}
