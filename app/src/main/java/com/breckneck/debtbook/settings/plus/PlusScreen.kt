package com.breckneck.debtbook.settings.plus

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.subscription.*
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.ads.RecoveryCode
import com.breckneck.debtbook.settings.main.SubscriptionTool
import com.breckneck.debtbook.settings.openSettingsIntent
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

internal fun price(kopecks: Int): String =
    NumberFormat.getNumberInstance().format(kopecks.toBigDecimal().movePointLeft(2)) + " ₽"

private fun date(time: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))

private val PlusPlace.copyIds get() = when (this) {
    PlusPlace.SETTINGS -> R.string.plus_title to R.string.plus_description
    PlusPlace.CHECKS, PlusPlace.OVERVIEW -> R.string.plus_checks to R.string.subscription_checks
    PlusPlace.SPLIT -> R.string.plus_split to R.string.subscription_split
    PlusPlace.PURCHASE -> R.string.plus_purchase to R.string.subscription_until_income
    PlusPlace.LIMITS -> R.string.plus_limits to R.string.subscription_limits_active
    PlusPlace.ORDERS -> R.string.plus_orders to R.string.subscription_orders_active
    PlusPlace.WEEKLY -> R.string.weekly_title to R.string.weekly_benefit
    PlusPlace.COMPARISON -> R.string.plus_comparison to R.string.subscription_changes_active
}

@Composable
internal fun PlusScreen(vm: PlusViewModel, close: () -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val active by vm.active.collectAsStateWithLifecycle()
    val colors = bubbleColors()
    val status = ui.status
    var restoring by rememberSaveable { mutableStateOf(false) }
    var stopping by rememberSaveable { mutableStateOf(false) }
    var extending by rememberSaveable(status?.lastInvoice) { mutableStateOf(false) }
    val blocked = status?.blocked == true
    val stale = status?.active == true && !active
    val managed = active || status?.renewing == true || blocked || stale
    val pending = status?.pending
    val hasOffer = ui.canPay && status?.canBuy == true && (!managed || extending || pending != null)
    val context = LocalContext.current
    val events = LocalPlanEvents.current
    val scroll = rememberScrollState()
    LaunchedEffect(status?.lastInvoice) { if (status?.active == true) scroll.scrollTo(0) }

    Surface(Modifier.fillMaxSize(), color = colors.hero, contentColor = colors.onHero) {
        BoxWithConstraints(Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .background(colors.background)
            .navigationBarsPadding()
            .background(colors.hero)) {
            val art = (maxHeight * .235f).coerceIn(122.dp, 244.dp)
            val panelHeight = (maxHeight - art + 18.dp).coerceAtLeast(0.dp)
            Column(Modifier.fillMaxWidth().verticalScroll(scroll).testTag("plusScroll"),
                verticalArrangement = Arrangement.spacedBy((-18).dp)) {
                PlusIllustration(vm.place, Modifier.fillMaxWidth().height(art))
                Surface(
                    Modifier.fillMaxWidth().heightIn(min = panelHeight),
                    shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                    color = colors.background, contentColor = colors.ink,
                ) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val (title, detail) = vm.place.copyIds
                            val headerId = when {
                                blocked && status.problem == "no_device" -> R.string.plus_device_unavailable
                                blocked -> R.string.plus_moved
                                stale -> R.string.plus_cached
                                pending?.automatic == true || (status?.renewing == true && !active) -> R.string.plus_waiting_renewal
                                pending != null -> R.string.plus_pending
                                active -> R.string.plus_active
                                status?.state == "expired" -> R.string.plus_expired
                                else -> title
                            }
                            Text(stringResource(headerId), Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            if (blocked && status.problem != "no_device") {
                                Text(stringResource(R.string.plus_moved_help), color = colors.muted)
                            }
                            if (status?.state == "refunded" && pending == null) {
                                Text(stringResource(R.string.plus_refunded), color = colors.action)
                            }
                            if (pending == null && !managed) {
                                Text(stringResource(detail), color = colors.muted)
                            }
                            if (!stale && (managed || pending != null || status?.state == "expired")) {
                                AccountSummary(ui, active)
                            }
                            if (status == null && ui.message == null) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                            if (ui.message != null) {
                                Text(stringResource(requireNotNull(ui.message)),
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    color = if (ui.message == R.string.plus_network) colors.danger else colors.action)
                            }
                            if (hasOffer) {
                                Offers(requireNotNull(status), ui.busy) { vm.buy(it, events) }
                            } else if (active && ui.canPay && status?.canBuy == true) {
                                BubbleButton(planClick(PlanAction.RENEW) { extending = true },
                                    Modifier.fillMaxWidth().planExposure(PlanAction.RENEW, !ui.busy), enabled = !ui.busy) {
                                    Text(stringResource(R.string.plus_extend))
                                }
                            } else if (!managed && pending == null && status != null && ui.message == null) {
                                Text(stringResource(R.string.plus_unavailable), color = colors.muted)
                            }
                            if (pending != null || !hasOffer || ui.message != null) {
                                BubbleOutlinedButton(planClick(PlanAction.REFRESH, vm::refresh),
                                    Modifier.fillMaxWidth().planExposure(PlanAction.REFRESH, !ui.busy), enabled = !ui.busy) {
                                    Text(stringResource(R.string.remove_ads_check))
                                }
                            }
                            if (status?.renewing == true || pending?.automatic == false) {
                                val action = if (status.renewing) PlanAction.STOP_RENEWAL else PlanAction.ABANDON
                                BubbleOutlinedButton(planClick(action) { stopping = true },
                                    Modifier.fillMaxWidth().planExposure(action, !ui.busy), enabled = !ui.busy) {
                                    Text(stringResource(if (action == PlanAction.ABANDON) R.string.plus_abandon else R.string.plus_stop))
                                }
                            }
                            if (!blocked && ui.code != null && (status?.lastInvoice != null || active || pending != null)) {
                                BubbleGroup {
                                    Column(Modifier.padding(14.dp).planExposure(PlanAction.COPY_CODE)) {
                                        RecoveryCode(requireNotNull(ui.code), hint = R.string.plus_keep_code) {
                                            events?.press(PlanAction.COPY_CODE)
                                        }
                                    }
                                }
                            }
                            Benefits()
                            if (managed || pending != null || (ui.canPay && !status?.prices.isNullOrEmpty())) {
                                TextButton(planClick(PlanAction.TERMS) {
                                    context.openSettingsIntent(Intent(Intent.ACTION_VIEW, PLUS_OFFER.toUri()))
                                }, Modifier.fillMaxWidth().planExposure(PlanAction.TERMS)) {
                                    Text(stringResource(R.string.plus_terms), color = colors.action, textAlign = TextAlign.Center)
                                }
                            }
                            if (blocked || !managed && pending == null) {
                                TextButton(planClick(PlanAction.RESTORE) { vm.editCode(); restoring = true },
                                    Modifier.fillMaxWidth().testTag("plusRestore").planExposure(PlanAction.RESTORE, !ui.busy),
                                    enabled = !ui.busy) {
                                    Text(stringResource(R.string.remove_ads_restore), color = colors.action)
                                }
                            }
                            PlusHelp()
                        }
                    }
                }
            }
            Box(Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 10.dp)) {
                BubbleIconButton(onClick = planClick(PlanAction.CLOSE, close),
                    modifier = Modifier.planExposure(PlanAction.CLOSE), containerColor = colors.heroBorder) {
                    Icon(Icons.Filled.Close, stringResource(R.string.remove_ads_promo_close), tint = colors.onHero)
                }
            }
        }
    }

    if (restoring) PlanTracking(PlanScreen.PLUS_RESTORE, vm.place) {
        RestorePlus(vm, ui) { restoring = false }
    }
    if (stopping) PlanTracking(PlanScreen.PLUS_CANCEL, vm.place) {
        val stopEvents = LocalPlanEvents.current
        val renewal = status?.renewing == true
        ConfirmationBottomSheet(
            title = stringResource(if (renewal) R.string.plus_stop else R.string.plus_abandon),
            message = when {
                !renewal -> stringResource(R.string.plus_abandon_message)
                !active || pending?.automatic == true -> stringResource(R.string.plus_stop_waiting)
                else -> stringResource(R.string.plus_stop_message, date(requireNotNull(status).validUntil))
            },
            confirmText = stringResource(if (renewal) R.string.plus_stop else R.string.plus_abandon),
            dismissText = stringResource(R.string.cancel),
            enabled = !ui.busy,
            onConfirm = { if (!ui.busy) { stopEvents?.press(PlanAction.CONFIRM_STOP); vm.cancel(stopEvents) } },
            onDismiss = {
                if (ui.message !in listOf(R.string.plus_cancelled, R.string.plus_already_sent, R.string.plus_abandoned)) {
                    stopEvents?.press(PlanAction.DISMISS)
                }
                stopping = false
            },
            hideRequested = ui.message in listOf(R.string.plus_cancelled, R.string.plus_already_sent, R.string.plus_abandoned),
            errorMessage = if (ui.message == R.string.plus_network) stringResource(R.string.plus_network) else null,
        )
    }
}

@Composable
private fun AccountSummary(ui: PlusUi, active: Boolean) {
    val status = ui.status
    val colors = bubbleColors()
    if (status == null) {
        Text(stringResource(R.string.plus_cached), color = colors.muted)
        return
    }
    val until = date(status.validUntil)
    val pending = status.pending
    BubbleGroup {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (status.validUntil > 0) {
                Text(stringResource(if (status.state == "active") R.string.plus_until else R.string.plus_ended, until),
                    fontWeight = FontWeight.SemiBold)
            }
            if (status.renewing && pending == null && status.state == "active") {
                Text(stringResource(R.string.plus_next_payment, price(requireNotNull(status.renewalPrice)), until))
            } else if (pending?.automatic == true) {
                Text(stringResource(R.string.plus_already_sent))
            } else if (status.renewing) {
                Text(stringResource(R.string.plus_waiting), color = colors.muted)
            } else if (active && pending == null) {
                Text(stringResource(R.string.plus_manual), color = colors.muted)
            }
            if (pending != null) Text(stringResource(R.string.plus_waiting), color = colors.muted)
            (pending?.number ?: status.lastInvoice)?.let {
                Text(stringResource(R.string.plus_number, it), style = MaterialTheme.typography.bodySmall, color = colors.muted)
            }
        }
    }
}

@Composable
private fun Offers(status: PlusStatus, busy: Boolean, buy: (PlusOffer) -> Unit) {
    val colors = bubbleColors()
    val pending = status.pending
    val monthly = status.prices.getValue(PlusPlan.MONTH)
    val annual = status.prices.getValue(PlusPlan.YEAR)
    var selected by rememberSaveable(monthly, annual) { mutableStateOf(PlusPlan.MONTH) }
    var consent by rememberSaveable(selected, monthly, annual, status.recurringAllowed) { mutableStateOf(false) }
    val plan = pending?.plan ?: selected
    val cost = pending?.price ?: status.prices.getValue(plan)
    val auto = pending?.recurring ?: (consent && status.recurringAllowed)
    val offer = PlusOffer(plan, cost, auto)

    if (pending == null) {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in PlusPlan.entries) {
                val isYear = option == PlusPlan.YEAR
                val action = if (isYear) PlanAction.YEAR else PlanAction.MONTH
                val chosen = option == selected
                val bg = if (chosen) colors.mint else colors.paper
                val text = if (chosen) colors.onMint else colors.ink
                Surface(Modifier.fillMaxWidth().testTag("plus-" + option.id).planExposure(action, !busy)
                    .selectable(chosen, enabled = !busy, role = Role.RadioButton, onClick = planClick(action) { selected = option }),
                    shape = RoundedCornerShape(18.dp), color = bg, contentColor = text,
                    border = BorderStroke(1.dp, if (chosen) colors.action else colors.border)) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp).heightIn(min = 40.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RadioButton(chosen, onClick = null, colors = RadioButtonDefaults.colors(
                            selectedColor = colors.onMint, unselectedColor = colors.muted,
                        ))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(if (isYear) R.string.plus_year else R.string.plus_month),
                                fontWeight = FontWeight.SemiBold)
                            if (isYear && annual < monthly * 12) {
                                Text(stringResource(R.string.plus_savings, price(monthly * 12 - annual)),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Text(price(status.prices.getValue(option)), fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
        if (status.recurringAllowed) {
            val events = LocalPlanEvents.current
            val action = if (consent) PlanAction.AUTO_RENEW_OFF else PlanAction.AUTO_RENEW_ON
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("plusRenewal").planExposure(action, !busy)
                .toggleable(consent, enabled = !busy, role = Role.Checkbox) {
                    events?.press(action)
                    consent = it
                }.padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(consent, onCheckedChange = null,
                    colors = CheckboxDefaults.colors(checkedColor = colors.action, checkmarkColor = colors.onAction))
                Text(stringResource(if (plan == PlusPlan.YEAR) R.string.plus_auto_year else R.string.plus_auto_month,
                    price(cost)), style = MaterialTheme.typography.bodyMedium)
            }
        }
    } else {
        Text(stringResource(if (plan == PlusPlan.YEAR) R.string.plus_year else R.string.plus_month) + " · " + price(cost),
            fontWeight = FontWeight.Bold)
    }
    val note = when {
        !auto -> R.string.plus_manual
        plan == PlusPlan.MONTH -> R.string.plus_recurring_month
        else -> R.string.plus_recurring_year
    }
    Text(stringResource(note, price(cost)), color = colors.muted, style = MaterialTheme.typography.bodyMedium)
    if (BuildConfig.DEBUG) Text(stringResource(R.string.remove_ads_test_mode), color = colors.muted,
        style = MaterialTheme.typography.bodySmall)
    val action = if (pending == null) PlanAction.BUY else PlanAction.CONTINUE
    val valid = status.prices[plan] == cost && (!auto || status.recurringAllowed)
    if (!valid) Text(stringResource(R.string.plus_changed), color = colors.danger)
    BubbleButton({ buy(offer) }, Modifier.fillMaxWidth().testTag("plusBuy").planExposure(action, !busy && valid),
        enabled = !busy && valid) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else Text(stringResource(if (pending == null) R.string.plus_buy else R.string.plus_continue, price(cost)),
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun Benefits() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val action = if (expanded) PlanAction.HIDE_BENEFITS else PlanAction.BENEFITS
    val colors = bubbleColors()
    TextButton(planClick(action) { expanded = !expanded }, Modifier.fillMaxWidth().planExposure(action)) {
        Text(stringResource(if (expanded) R.string.plus_collapse else R.string.plus_benefits), color = colors.action)
    }
    if (expanded) BubbleGroup {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val benefits = SubscriptionTool.entries.map { it.unlockedDetail } + listOf(
                R.string.weekly_benefit, R.string.subscription_ads, R.string.plus_device_limit, R.string.plus_offline,
            )
            for (id in benefits) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.CheckCircle, null, tint = colors.action, modifier = Modifier.size(20.dp))
                    Text(stringResource(id), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
