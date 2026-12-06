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
        assertEquals(2, eligible.bannerVisitsLeft)
    }

    @Test fun `banner is chosen once per eligible visit and replaces the third slot`() {
        val first = AdRemovalPromotionSchedule().enterVisit(firstVisit)
            .copy(actionCompletedInVisit = true)
            .enterVisit(firstVisit + gap).chooseBanner()
        val reopened = first.enterVisit(firstVisit + gap + 1)
        assertSame(reopened, reopened.chooseBanner())
        assertEquals(2, reopened.bannerVisitsLeft)
        val second = reopened.enterVisit(firstVisit + 2 * gap + 1).chooseBanner()
        assertEquals(false, second.promoteBannerInVisit)
        assertEquals(1, second.bannerVisitsLeft)

        val third = second.enterVisit(firstVisit + 3 * gap + 1).chooseBanner()
        assertEquals(true, third.promoteBannerInVisit)
        assertEquals(3, third.bannerVisitsLeft)
        assertEquals(AutomaticPaywallGate.BannerScheduled, third.automaticPaywall(firstVisit + 3 * gap + 1))
        val seen = third.copy(sawPromoBannerInVisit = true)
        assertEquals(AutomaticPaywallGate.BannerSeen, seen.automaticPaywall(firstVisit + 3 * gap + 1))
        val afterPromotion = seen.enterVisit(firstVisit + 4 * gap + 1).chooseBanner()
        assertFalse(afterPromotion.sawPromoBannerInVisit)
        assertEquals(false, afterPromotion.promoteBannerInVisit)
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
