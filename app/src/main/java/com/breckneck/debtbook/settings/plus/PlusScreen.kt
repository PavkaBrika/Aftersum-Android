package com.breckneck.debtbook.settings.plus

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.PlusDemoControls
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.subscription.*
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.settings.ads.RecoveryCode
import com.breckneck.debtbook.settings.openSettingsIntent
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

internal fun price(kopecks: Int): String =
    NumberFormat.getNumberInstance().format(kopecks.toBigDecimal().movePointLeft(2)) + " ₽"

internal fun paymentDate(time: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))

internal val PlusPlace.copyIds get() = when (this) {
    PlusPlace.SETTINGS -> R.string.plus_title to R.string.plus_description
    PlusPlace.CHECKS, PlusPlace.OVERVIEW -> R.string.plus_checks to R.string.plus_row_checks
    PlusPlace.SPLIT -> R.string.plus_split to R.string.plus_row_split
    PlusPlace.PURCHASE -> R.string.plus_purchase to R.string.plus_row_purchase
    PlusPlace.LIMITS -> R.string.plus_limits to R.string.plus_row_limits
    PlusPlace.ORDERS -> R.string.plus_orders to R.string.plus_row_orders
    PlusPlace.WEEKLY -> R.string.weekly_title to R.string.weekly_benefit
    PlusPlace.COMPARISON -> R.string.plus_comparison to R.string.plus_row_comparison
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
    val replaced = status?.codeReplaced == true
    val stale = status?.active == true && !active
    val managed = active || status?.renewing == true || blocked || stale
    val pending = status?.pending
    val hasOffer = ui.canPay && status?.canBuy == true && (!managed || extending || pending != null)
    val context = LocalContext.current
    val events = LocalPlanEvents.current
    val scroll = rememberScrollState()
    LaunchedEffect(status?.lastInvoice, pending?.number, ui.message) {
        if (status?.active == true || pending != null || ui.message != null) scroll.scrollTo(0)
    }

    PlusPanel(
        place = vm.place, scroll = scroll, close = close,
        offerStatus = status.takeIf { hasOffer },
        busy = ui.busy, buy = vm::buy,
        intro = {
            val (title, detail) = vm.place.copyIds
            val headerId = when {
                replaced -> R.string.plus_code_replaced
                blocked && status.problem == "no_device" -> R.string.plus_device_unavailable
                blocked -> R.string.plus_moved
                stale -> R.string.plus_cached
                pending?.automatic == true || (status?.renewing == true && !active) -> R.string.plus_waiting_renewal
                pending != null -> R.string.plus_pending
                active -> R.string.plus_active
                status?.state == "expired" -> R.string.plus_expired
                else -> title
            }
            PlusHeadline(headerId, detail.takeIf { !replaced && pending == null && !managed })
            if (blocked && status.problem != "no_device") {
                Text(stringResource(R.string.plus_moved_help), color = colors.muted)
            }
            if (status?.state == "refunded" && pending == null) {
                Text(stringResource(R.string.plus_refunded), color = colors.action)
            }
            if (replaced) {
                Text(stringResource(R.string.plus_code_replaced_help), color = colors.muted)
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
        },
        controls = {
            if (!hasOffer && active && ui.canPay && status?.canBuy == true) {
                BubbleButton(planClick(PlanAction.RENEW) { extending = true },
                    Modifier.fillMaxWidth().planExposure(PlanAction.RENEW, !ui.busy), enabled = !ui.busy) {
                    Text(stringResource(R.string.plus_extend))
                }
            } else if (!hasOffer && !replaced && !managed && pending == null && status != null && ui.message == null) {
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
            if (BuildConfig.DEBUG && status?.active == true && active) {
                PlusDemoControls(status, !ui.busy, vm::refresh)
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
        },
        footer = { offer ->
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                if (blocked || !managed && pending == null) {
                    TextButton(planClick(PlanAction.RESTORE) { vm.editCode(); restoring = true },
                        Modifier.testTag("plusRestore").planExposure(PlanAction.RESTORE, !ui.busy),
                        enabled = !ui.busy) {
                        Text(stringResource(R.string.remove_ads_restore), color = colors.action)
                    }
                }
                PlusHelp(enabled = !ui.busy, label = R.string.plus_help_short)
            }
            if (managed || pending != null || (ui.canPay && !status?.prices.isNullOrEmpty())) {
                PlusTerms(offer) {
                    context.openSettingsIntent(Intent(Intent.ACTION_VIEW, PLUS_OFFER.toUri()))
                }
            }
        },
    )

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
                else -> stringResource(R.string.plus_stop_message, paymentDate(requireNotNull(status).validUntil))
            },
            confirmText = stringResource(if (renewal) R.string.plus_stop else R.string.plus_abandon),
            dismissText = stringResource(R.string.cancel),
            enabled = !ui.busy,
            onConfirm = { if (!ui.busy) { stopEvents?.press(PlanAction.CONFIRM_STOP); vm.cancel(stopEvents) } },
            onDismiss = {
                if (!replaced && ui.message !in listOf(R.string.plus_cancelled, R.string.plus_already_sent, R.string.plus_abandoned)) {
                    stopEvents?.press(PlanAction.DISMISS)
                }
                stopping = false
            },
            hideRequested = replaced || ui.message in listOf(R.string.plus_cancelled, R.string.plus_already_sent, R.string.plus_abandoned),
            errorMessage = if (ui.message == R.string.plus_network) stringResource(R.string.plus_network) else null,
        )
    }
}

@Composable
private fun PlusTerms(offer: PlusOffer?, open: () -> Unit) {
    val colors = bubbleColors()
    if (offer != null) {
        val note = when {
            !offer.recurring -> R.string.plus_manual
            offer.plan == PlusPlan.MONTH -> R.string.plus_recurring_month
            else -> R.string.plus_recurring_year
        }
        Text(
            stringResource(note, price(offer.price)), Modifier.fillMaxWidth(),
            color = colors.muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
        )
    }
    TextButton(planClick(PlanAction.TERMS, open), Modifier.fillMaxWidth().planExposure(PlanAction.TERMS)) {
        Text(
            stringResource(if (offer == null) R.string.plus_terms else R.string.plus_agreement),
            color = colors.action, textAlign = TextAlign.Center, textDecoration = TextDecoration.Underline,
            style = MaterialTheme.typography.bodySmall,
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
    val until = paymentDate(status.validUntil)
    val pending = status.pending
    BubbleGroup {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (status.validUntil > 0) {
                Text(stringResource(if (status.state == "active") R.string.plus_until else R.string.plus_ended, until),
                    style = MaterialTheme.typography.bodyLarge.bubbleHeading())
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
