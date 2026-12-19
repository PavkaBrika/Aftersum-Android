package com.breckneck.debtbook.planning

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.testing.recreateLauncherActivity
import org.junit.Assert.*
import org.junit.Test

class GoalPlanningTest : PlanningJourney() {
    @Test fun withdrawingAndArchivingKeepsAllHistoryAndAllowsRestoring() {
        tab("goals")
        act("Наушники")
        compose.awaitRoute("GoalDetails")
        act(R.string.goal_actions)
        text(R.string.goal_edit)
        compose.onNodeWithText(str(R.string.goal_archive)).assertDoesNotExist()
        back()
        act(R.string.goal_withdraw)
        input(R.string.sum, "12000")
        node(hasTestTag("goal_adjustment_confirm")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(8000) { repo.getAllAppData().goalList.first { it.id == 1 }.savedSum.signum() == 0 }
        compose.waitUntil(8000) { compose.onAllNodesWithTag("goal_adjustment_confirm").fetchSemanticsNodes().isEmpty() }
        val movements = repo.getAllAppData().goalDepositList
        act(R.string.goal_actions)
        act(R.string.goal_archive)
        compose.awaitRoute("Goals")
        val archive = str(R.string.goal_archive_count, 1)
        scrollTo(hasText(archive))
        compose.onNodeWithText("Наушники").assertDoesNotExist()
        act(archive)
        scrollTo(hasText("Наушники"))
        capture("archive-list")
        act("Наушники")
        compose.awaitRoute("GoalDetails")
        text(R.string.goal_archived_on)
        compose.onNodeWithText(str(R.string.goal_withdraw)).assertDoesNotExist()
        compose.onNodeWithText(str(R.string.goal_top_up)).assertDoesNotExist()
        scrollTo(hasText(str(R.string.goal_withdrawal)))
        capture("archive")
        act(R.string.goal_restore)
        compose.awaitRoute("Goals")
        node(hasText("Наушники"))
        assertEquals(movements, repo.getAllAppData().goalDepositList)
        assertNull(repo.getAllAppData().goalList.first { it.id == 1 }.archivedDay)
    }

    @Test fun splitRemembersPairCapsTheSecondPaymentAndKeepsHistory() {
        settings()
        tab("goals")
        act(R.string.split_title)
        compose.awaitRoute("SplitContribution")
        if (BuildConfig.PLUS_ENABLED) {
            text(R.string.split_locked)
            back()
            settings(legacyPlus = true)
            tab("goals")
            act(R.string.split_title)
            compose.awaitRoute("SplitContribution")
        } else {
            compose.onNodeWithText(str(R.string.split_locked)).assertDoesNotExist()
        }
        act(str(R.string.split_first) + " · RUB")
        act("Путешествие · RUB")
        input(R.string.split_percent, "70")
        input(R.string.split_payment, "10000")
        hideKeyboard()
        compose.recreateLauncherActivity()
        node(hasText(str(R.string.split_amount, "Путешествие", 70)))
        scrollTo(hasText(str(R.string.split_confirm)))
        capture("split-preview")
        act(R.string.split_confirm)
        text(R.string.split_done)
        val first = repo.getAllAppData()
        assertEquals(2, first.goalDepositList.size)
        assertEquals(1, first.goalDepositList.mapNotNull { it.splitId }.distinct().size)
        assertEquals(2, first.goalSplitRule?.firstId)
        assertEquals(70, first.goalSplitRule?.firstPercent)
        act("Путешествие")
        compose.awaitRoute("GoalDetails")
        scrollTo(hasText(str(R.string.goal_split_movement)))
        back()
        compose.awaitRoute("SplitContribution")
        back()
        compose.awaitRoute("Goals")
        act(R.string.split_title)
        compose.awaitRoute("SplitContribution")
        node(hasText(str(R.string.split_amount, "Путешествие", 70)))
        input(R.string.split_payment, "20000")
        hideKeyboard()
        scrollTo(hasText(str(R.string.split_confirm)))
        node(hasText(rub(3000)))
        capture("split-reuse")
        act(R.string.split_confirm)
        text(R.string.split_done)
        compose.recreateLauncherActivity()
        text(R.string.split_done)
        node(hasText(rub(3000)))
        val second = repo.getAllAppData()
        assertEquals(4, second.goalDepositList.size)
        assertEquals(2, second.goalDepositList.mapNotNull { it.splitId }.distinct().size)
        assertEquals("18000", second.goalList.first { it.id == 1 }.savedSum.toPlainString())
        assertEquals("33000", second.goalList.first { it.id == 2 }.savedSum.toPlainString())
    }
}
