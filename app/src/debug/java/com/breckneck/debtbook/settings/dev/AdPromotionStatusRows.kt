package com.breckneck.debtbook.settings.dev

import android.text.format.DateFormat
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.AdPromotionAvailability
import com.breckneck.debtbook.core.AdPromotionStatus
import com.breckneck.debtbook.core.AdRemovalPromotionSchedule
import com.breckneck.debtbook.core.AdStage
import com.breckneck.debtbook.core.AutomaticPaywallGate
import com.breckneck.debtbook.core.InterstitialGate
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.SettingsRow
import java.util.Date

@Composable
internal fun AdPromotionStatusRows(status: AdPromotionStatus, bannerPreview: Boolean, paywallPreview: Boolean) {
    val border = bubbleColors().border
    val schedule = status.schedule
    val adsUnavailable = when (status.availability) {
        AdPromotionAvailability.AdsOff -> stringResource(R.string.dev_ads_status_off)
        AdPromotionAvailability.Purchased -> stringResource(R.string.dev_ads_status_purchased)
        else -> null
    }
    val offerUnavailable = adsUnavailable ?: when (status.availability) {
        AdPromotionAvailability.CheckoutUnavailable -> stringResource(R.string.dev_purchase_unavailable)
        AdPromotionAvailability.CheckingCheckout -> stringResource(R.string.dev_ads_checking_checkout)
        else -> null
    }
    val bannerStatus = when {
        bannerPreview -> stringResource(R.string.dev_ads_banner_preview_status)
        offerUnavailable != null -> offerUnavailable
        !schedule.returningAfterUsefulVisit -> firstUsefulVisitStatus(schedule)
        schedule.sawPromoBannerInVisit -> stringResource(R.string.dev_ads_banner_shown)
        schedule.promoteBannerInVisit == true -> stringResource(R.string.dev_ads_banner_this_visit)
        schedule.promoteBannerInVisit == null -> stringResource(R.string.dev_ads_banner_slot_pending)
        else -> pluralStringResource(R.plurals.dev_ads_banner_visits_left, schedule.bannerVisitsLeft, schedule.bannerVisitsLeft)
    }
    HorizontalDivider(color = border)
    SettingsRow(
        stringResource(R.string.dev_ads_stage),
        detail = if (!status.bannersSupported) stringResource(R.string.dev_ads_webview) else stringResource(when (status.stage) {
            AdStage.Quiet -> R.string.dev_ad_stage_quiet
            AdStage.Banner -> R.string.dev_ad_stage_banner
            AdStage.OnceDaily -> R.string.dev_ad_stage_once
            AdStage.TwiceDaily -> R.string.dev_ad_stage_twice
            AdStage.Inline -> R.string.dev_ad_stage_inline
        }),
    )
    HorizontalDivider(color = border)
    SettingsRow(
        stringResource(R.string.dev_ads_interstitial_status),
        detail = if (adsUnavailable != null && !paywallPreview) adsUnavailable
            else interstitialStatus(status, paywallPreview),
    )
    HorizontalDivider(color = border)
    SettingsRow(stringResource(R.string.dev_ads_banner_status), detail = bannerStatus)
    HorizontalDivider(color = border)
    SettingsRow(
        stringResource(R.string.dev_ads_autopaywall_status),
        detail = if (paywallPreview) stringResource(R.string.dev_ads_autopaywall_interstitial_preview)
            else offerUnavailable ?: automaticPaywallStatus(status, bannerPreview),
    )
}

@Composable
private fun firstUsefulVisitStatus(schedule: AdRemovalPromotionSchedule): String =
    if (schedule.actionCompletedInVisit) {
        stringResource(
            R.string.dev_ads_waiting_for_new_visit,
            AdRemovalPromotionSchedule.VISIT_GAP_MS / 60_000,
        )
    } else {
        stringResource(R.string.dev_ads_first_useful_visit)
    }

@Composable
private fun automaticPaywallStatus(status: AdPromotionStatus, bannerPreview: Boolean): String {
    val schedule = status.schedule
    if (bannerPreview) return stringResource(R.string.dev_ads_autopaywall_preview_status)
    if (status.checkoutPending) return stringResource(R.string.dev_ads_autopaywall_checkout_pending)
    return when (schedule.automaticPaywall(status.now)) {
        AutomaticPaywallGate.FirstUsefulVisit -> firstUsefulVisitStatus(schedule)
        AutomaticPaywallGate.BannerSeen -> stringResource(R.string.dev_ads_autopaywall_banner_seen)
        AutomaticPaywallGate.BannerScheduled -> stringResource(R.string.dev_ads_autopaywall_banner_scheduled)
        AutomaticPaywallGate.UsefulAction -> stringResource(R.string.dev_ads_autopaywall_action)
        AutomaticPaywallGate.Cooldown -> {
            val context = LocalContext.current
            val availableAt = Date(schedule.autoPaywallAvailableAt)
            stringResource(
                R.string.dev_ads_autopaywall_cooldown,
                DateFormat.getMediumDateFormat(context).format(availableAt),
                DateFormat.getTimeFormat(context).format(availableAt),
            )
        }
        AutomaticPaywallGate.Ready -> stringResource(
            if (status.interstitialGate == InterstitialGate.Ready && status.interstitialLoaded) {
                R.string.dev_ads_autopaywall_ready
            } else R.string.dev_ads_autopaywall_waiting_for_interstitial,
        )
    }
}

@Composable
private fun interstitialStatus(status: AdPromotionStatus, paywallPreview: Boolean): String = when (val gate = status.interstitialGate) {
    InterstitialGate.Stage -> stringResource(R.string.dev_ads_stage_block)
    InterstitialGate.LowMemory -> stringResource(R.string.dev_ads_low_memory)
    InterstitialGate.Frequency -> stringResource(R.string.dev_ads_frequency)
    InterstitialGate.QuietTime -> stringResource(R.string.dev_ads_quiet_time)
    InterstitialGate.Cooldown -> stringResource(R.string.dev_ads_interstitial_cooldown)
    InterstitialGate.SessionLimit -> stringResource(R.string.dev_ads_interstitial_limit)
    InterstitialGate.Showing -> stringResource(R.string.dev_ads_interstitial_showing)
    is InterstitialGate.ActionsRemaining -> pluralStringResource(
        R.plurals.dev_ads_interstitial_actions_remaining, gate.count, gate.count,
    )
    InterstitialGate.Ready -> stringResource(
        when {
            paywallPreview -> R.string.dev_ads_interstitial_paywall_ready
            status.interstitialLoaded -> R.string.dev_ads_interstitial_ready
            status.retryPending -> R.string.dev_ads_interstitial_retry
            else -> R.string.dev_ads_interstitial_pending
        },
    )
}
