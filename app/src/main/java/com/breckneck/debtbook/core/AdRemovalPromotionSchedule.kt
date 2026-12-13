package com.breckneck.debtbook.core

import android.content.SharedPreferences
import androidx.core.content.edit

internal data class AdRemovalPromotionSchedule(
    val lastVisitActivityAt: Long = 0L,
    val returningAfterUsefulVisit: Boolean = false,
    val actionCompletedInVisit: Boolean = false,
    val bannerVisitsLeft: Int = BANNER_INTERVAL,
    val promoteBannerInVisit: Boolean? = null,
    val sawPromoBannerInVisit: Boolean = false,
    val lastAutomaticPaywallAt: Long = 0L,
) {
    fun enterVisit(now: Long): AdRemovalPromotionSchedule =
        if (lastVisitActivityAt != 0L && now - lastVisitActivityAt < VISIT_GAP_MS) {
            copy(lastVisitActivityAt = now)
        } else {
            copy(
                lastVisitActivityAt = now,
                returningAfterUsefulVisit = returningAfterUsefulVisit || actionCompletedInVisit,
                actionCompletedInVisit = false,
                promoteBannerInVisit = null,
                sawPromoBannerInVisit = false,
            )
        }

    // Call only after confirming that the advertising slot and the purchase are available.
    fun chooseBanner(): AdRemovalPromotionSchedule {
        if (!returningAfterUsefulVisit || promoteBannerInVisit != null) return this
        val promotion = bannerVisitsLeft == 1
        return copy(
            promoteBannerInVisit = promotion,
            bannerVisitsLeft = if (promotion) BANNER_INTERVAL else bannerVisitsLeft - 1,
        )
    }

    val autoPaywallAvailableAt: Long
        get() = if (lastAutomaticPaywallAt == 0L) 0L else lastAutomaticPaywallAt + AUTO_PAYWALL_GAP_MS

    fun automaticPaywall(now: Long): AutomaticPaywallGate = when {
        !returningAfterUsefulVisit -> AutomaticPaywallGate.FirstUsefulVisit
        sawPromoBannerInVisit -> AutomaticPaywallGate.BannerSeen
        promoteBannerInVisit == true -> AutomaticPaywallGate.BannerScheduled
        now < autoPaywallAvailableAt -> AutomaticPaywallGate.Cooldown
        !actionCompletedInVisit -> AutomaticPaywallGate.UsefulAction
        else -> AutomaticPaywallGate.Ready
    }

    companion object {
        const val VISIT_GAP_MS = 30 * 60_000L
        const val AUTO_PAYWALL_GAP_MS = 7 * 24 * 60 * 60_000L
        const val BANNER_INTERVAL = 5
    }
}

internal enum class AutomaticPaywallGate { Ready, FirstUsefulVisit, BannerSeen, BannerScheduled, Cooldown, UsefulAction }

internal class AdRemovalPromotionStore(private val preferences: SharedPreferences) {
    init {
        if (!preferences.contains("bannerCycleV5")) {
            val old = preferences.getInt("bannerVisitsLeft", 3)
            preferences.edit {
                putInt("bannerVisitsLeft", if (old in 1..3) old + 2 else AdRemovalPromotionSchedule.BANNER_INTERVAL)
                putBoolean("bannerCycleV5", true)
            }
        }
    }

    var schedule = AdRemovalPromotionSchedule(
        lastVisitActivityAt = preferences.getLong("lastVisitActivityAt", 0L),
        returningAfterUsefulVisit = preferences.getBoolean("returningAfterUsefulVisit", false),
        actionCompletedInVisit = preferences.getBoolean("actionCompletedInVisit", false),
        bannerVisitsLeft = preferences.getInt("bannerVisitsLeft", AdRemovalPromotionSchedule.BANNER_INTERVAL),
        promoteBannerInVisit = if (preferences.contains("promoteBannerInVisit")) {
            preferences.getBoolean("promoteBannerInVisit", false)
        } else {
            null
        },
        sawPromoBannerInVisit = preferences.getBoolean("sawPromoBannerInVisit", false),
        lastAutomaticPaywallAt = preferences.getLong("lastAutomaticPaywallAt", 0L),
    )
        private set

    fun update(next: AdRemovalPromotionSchedule) {
        if (schedule == next) return
        schedule = next
        preferences.edit {
            putLong("lastVisitActivityAt", next.lastVisitActivityAt)
            putBoolean("returningAfterUsefulVisit", next.returningAfterUsefulVisit)
            putBoolean("actionCompletedInVisit", next.actionCompletedInVisit)
            putInt("bannerVisitsLeft", next.bannerVisitsLeft)
            val selected = next.promoteBannerInVisit
            if (selected == null) remove("promoteBannerInVisit") else putBoolean("promoteBannerInVisit", selected)
            putBoolean("sawPromoBannerInVisit", next.sawPromoBannerInVisit)
            putLong("lastAutomaticPaywallAt", next.lastAutomaticPaywallAt)
        }
    }
}

internal data class AdPromotionStatus(
    val schedule: AdRemovalPromotionSchedule,
    val availability: AdPromotionAvailability,
    val checkoutPending: Boolean,
    val interstitialLoaded: Boolean,
    val interstitialGate: InterstitialGate,
    val now: Long,
    val retryPending: Boolean = false,
)

internal enum class AdPromotionAvailability { Ready, AdsOff, Purchased, CheckoutUnavailable, CheckingCheckout }
