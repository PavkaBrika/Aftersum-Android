package com.breckneck.debtbook.core

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdFrequencyTest {
    private val start = Calendar.getInstance().apply { set(2026, Calendar.JANUARY, 12, 10, 0, 0) }.timeInMillis
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val visitGap = AdRemovalPromotionSchedule.VISIT_GAP_MS

    @Test fun countsOnlyDistinctVisitsOnActiveDaysAndWaitsForUsefulHistory() {
        val empty = AdRemovalPromotionSchedule().enterVisit(start)
        assertEquals(AdStage.Quiet, empty.progress.stage)
        val saved = empty.copy(actionCompletedInVisit = true)
        val evening = saved.enterVisit(start + 6 * hour)
        assertEquals(AdStage.Quiet, evening.progress.stage)
        assertEquals(1, evening.progress.activeDays)
        val returned = evening.enterVisit(start + 10 * day)
        assertEquals(2, returned.progress.activeDays)
        assertEquals(AdStage.Banner, returned.progress.stage)
        assertFalse(returned.progress.canLoadFullscreen(start + 10 * day + hour))
        val stages = listOf(AdStage.OnceDaily, AdStage.OnceDaily, AdStage.TwiceDaily, AdStage.TwiceDaily,
            AdStage.TwiceDaily, AdStage.TwiceDaily, AdStage.TwiceDaily, AdStage.Inline, AdStage.Inline)
        var current = returned
        stages.forEachIndexed { index, stage ->
            current = current.enterVisit(start + (11 + index) * day)
            assertEquals(stage, current.progress.stage)
        }
        assertEquals(10, current.progress.activeDays)
    }

    @Test fun doesNotInterruptOneVisitAtMidnightOrCountTimeTravel() {
        val late = start + 14 * hour - visitGap / 2
        val saved = AdRemovalPromotionSchedule().enterVisit(late).copy(actionCompletedInVisit = true)
        val same = saved.enterVisit(late + visitGap - 1)
        assertEquals(saved.progress, same.progress)
        val next = saved.enterVisit(late + visitGap)
        assertEquals(AdStage.Banner, next.progress.stage)
        assertEquals(2, next.progress.activeDays)
        assertEquals(2, next.progress.startVisit(start, true).activeDays)
        assertEquals(2, next.progress.startVisit(start + day, true).activeDays)
    }

    @Test fun firstEligibleDayAfterLateActivationOrRestoreHasOnlyBanners() {
        var visit = AdRemovalPromotionSchedule()
        repeat(12) {
            visit = visit.enterVisit(start + it * day)
            assertEquals(AdStage.Quiet, visit.progress.stage)
        }
        val restored = visit.enterVisit(start + 12 * day, hasEntries = true)
        assertEquals(AdStage.Banner, restored.progress.stage)
        assertEquals(AdStage.Banner, restored.enterVisit(start + 12 * day + hour).progress.stage)
        assertEquals(AdStage.Inline, restored.enterVisit(start + 13 * day).progress.stage)
    }

    @Test fun visitAndSavingQuietTimesOnlyDelayPresentationDuringProgression() {
        val progress = AdProgress(activeDays = 2, firstBannerDay = 1).startVisit(start, true)
        assertEquals(AdStage.OnceDaily, progress.stage)
        assertTrue(progress.canLoadFullscreen(start))
        assertEquals(InterstitialGate.QuietTime, progress.block(start + 29_999))
        assertNull(progress.block(start + 30_000))
        val saved = progress.copy(lastSaveAt = start + 35_000)
        assertEquals(InterstitialGate.QuietTime, saved.block(start + 39_999))
        assertNull(saved.block(start + 40_000))
        assertEquals(InterstitialGate.Stage, saved.block(start + hour, AdStage.Banner))
        assertEquals(InterstitialGate.Stage, saved.block(start + hour, AdStage.Quiet))
    }

    @Test fun aSecondAdNeedsAnotherVisitAndFourHoursAndTheThirdNeeds24Hours() {
        val shown = start + 30_000
        val first = AdProgress(activeDays = 4, firstBannerDay = 1).startVisit(start, true).shown(shown)
        assertEquals(AdStage.TwiceDaily, first.stage)
        assertFalse(first.canLoadFullscreen(shown + day))
        val later = first.startVisit(start + hour, true)
        assertFalse(later.canLoadFullscreen(shown + 4 * hour - 1))
        assertTrue(later.canLoadFullscreen(shown + 4 * hour))
        assertFalse(later.canLoadFullscreen(shown + day - 1, AdStage.OnceDaily))
        assertTrue(later.canLoadFullscreen(shown + day, AdStage.OnceDaily))
        val next = later.shown(shown + 4 * hour).startVisit(start + 10 * hour, true)
        assertFalse(next.canLoadFullscreen(shown + day - 1))
        assertTrue(next.canLoadFullscreen(shown + day))
        assertFalse(next.canLoadFullscreen(shown + 3 * hour))
    }

    @Test fun tenthActiveDayReleasesVisitAndDailyLimitsEvenAfterTwoRecentShows() {
        val ninth = AdProgress(activeDays = 8, firstBannerDay = 1)
            .startVisit(start, true).shown(start + 8 * hour)
            .startVisit(start + 13 * hour, true).shown(start + 13 * hour)
        val nextMorning = start + 15 * hour
        assertEquals(InterstitialGate.Frequency, ninth.block(nextMorning))
        val tenth = ninth.startVisit(nextMorning, true).copy(lastSaveAt = nextMorning)
        assertEquals(AdStage.Inline, tenth.stage)
        assertTrue(tenth.canLoadFullscreen(nextMorning))
        assertNull(tenth.block(nextMorning))
        assertNull(tenth.shown(nextMorning).block(nextMorning))
        assertEquals(InterstitialGate.Frequency, tenth.block(nextMorning, AdStage.TwiceDaily))
    }

    @Test fun maxStageBypassesOnlyProgressionAndKeepsTheProcessPolicy() {
        var now = start
        var progress = AdProgress(existing = true).startVisit(now, false).copy(lastSaveAt = now)
        val policy = InterstitialPolicy { now }
        repeat(4) {
            assertTrue(progress.canLoadFullscreen(now))
            assertNull(progress.block(now))
            assertNull(policy.tryStart(9))
            val attempt = checkNotNull(policy.tryStart(10))
            assertTrue(policy.recordShow(attempt))
            progress = progress.shown(now)
            assertTrue(policy.finish(attempt, dismissed = true))
            now += 29_999
            assertNull(policy.tryStart(10))
            now++
        }
        assertEquals(InterstitialGate.SessionLimit, policy.gate(10))
    }
}
