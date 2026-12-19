package com.breckneck.debtbook.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AdRemovalPromotionScheduleTest {
    private val firstVisit = 1_700_000_000_000L
    private val gap = AdRemovalPromotionSchedule.VISIT_GAP_MS

    @Test fun `only a completed action in a previous visit starts banner rotation`() {
        val empty = AdRemovalPromotionSchedule().enterVisit(firstVisit)
        assertSame(empty, empty.chooseBanner())
        val emptyReturn = empty.enterVisit(firstVisit + gap)
        assertFalse(emptyReturn.returningAfterUsefulVisit)

        val saved = emptyReturn.copy(actionCompletedInVisit = true)
        assertEquals(AutomaticPaywallGate.FirstUsefulVisit, saved.automaticPaywall(firstVisit + gap))
        val briefReturn = saved.enterVisit(firstVisit + 2 * gap - 1)
        assertTrue(briefReturn.actionCompletedInVisit)
        assertFalse(briefReturn.returningAfterUsefulVisit)
        assertNull(briefReturn.chooseBanner().promoteBannerInVisit)

        val eligible = briefReturn.enterVisit(firstVisit + 3 * gap - 1).chooseBanner()
        assertTrue(eligible.returningAfterUsefulVisit)
        assertFalse(eligible.actionCompletedInVisit)
        assertEquals(false, eligible.promoteBannerInVisit)
        assertEquals(4, eligible.bannerVisitsLeft)
    }

    @Test fun plusSuppressesOverlappingOffersWithoutShorteningTheWeeklyLimit() {
        val paidScreen = AdRemovalPromotionSchedule(
            returningAfterUsefulVisit = true, actionCompletedInVisit = true, lastPlusAt = firstVisit,
        )
        assertTrue(paidScreen.quietAfterPlus(firstVisit + gap - 1))
        assertEquals(AutomaticPaywallGate.Cooldown, paidScreen.automaticPaywall(firstVisit + gap - 1))
        assertFalse(paidScreen.quietAfterPlus(firstVisit + gap))
        assertEquals(AutomaticPaywallGate.Ready, paidScreen.automaticPaywall(firstVisit + gap))
        val weekly = paidScreen.copy(lastAutomaticPaywallAt = firstVisit - gap)
        assertEquals(AutomaticPaywallGate.Cooldown, weekly.automaticPaywall(firstVisit + gap))
        assertEquals(firstVisit - gap + AdRemovalPromotionSchedule.AUTO_PAYWALL_GAP_MS, weekly.autoPaywallAvailableAt)
    }

    @Test fun everyFifthEligibleVisitReplacesTheNetworkBanner() {
        var visit = AdRemovalPromotionSchedule().enterVisit(firstVisit).copy(actionCompletedInVisit = true)
        for (i in 1..11) {
            visit = visit.enterVisit(firstVisit + i * gap).chooseBanner()
            assertSame(visit, visit.chooseBanner())
            assertEquals(i % 5 == 0, visit.promoteBannerInVisit)
            assertEquals(5 - i % 5, visit.bannerVisitsLeft)
            assertFalse(visit.sawPromoBannerInVisit)
            if (i % 5 == 0) {
                assertEquals(AutomaticPaywallGate.BannerScheduled, visit.automaticPaywall(firstVisit))
                visit = visit.copy(sawPromoBannerInVisit = true)
                assertEquals(AutomaticPaywallGate.BannerSeen, visit.automaticPaywall(firstVisit))
            }
        }
    }

    @Test fun `autopaywall needs a saved action this visit and waits seven days after showing`() {
        val returned = AdRemovalPromotionSchedule().enterVisit(firstVisit)
            .copy(actionCompletedInVisit = true)
            .enterVisit(firstVisit + gap).chooseBanner()
        val shownAt = firstVisit + gap + 60_000
        assertEquals(AutomaticPaywallGate.UsefulAction, returned.automaticPaywall(shownAt))
        val saved = returned.copy(actionCompletedInVisit = true)
        assertEquals(AutomaticPaywallGate.Ready, saved.automaticPaywall(shownAt))

        val shown = saved.copy(lastAutomaticPaywallAt = shownAt)
        val dueAt = shownAt + AdRemovalPromotionSchedule.AUTO_PAYWALL_GAP_MS
        val reopened = shown.enterVisit(dueAt - 1).chooseBanner()
            .copy(actionCompletedInVisit = true)
        assertEquals(dueAt, reopened.autoPaywallAvailableAt)
        assertEquals(AutomaticPaywallGate.Cooldown, reopened.automaticPaywall(dueAt - 1))
        assertEquals(AutomaticPaywallGate.Ready, reopened.automaticPaywall(dueAt))
    }
}
