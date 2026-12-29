package com.breckneck.debtbook.goal.details

import org.junit.Assert.assertEquals
import org.junit.Test

class GoalHistoryGroupTest {
    private val today = "2027-01-01"
    private val yesterday = "2026-12-31"

    @Test fun eachDayHasAHeadingEvenWithOneMovement() {
        val history = history(today, today, yesterday, "2026-12-30", "2026-12-29", "2026-12-29", null)
        assertEquals(
            listOf(
                Group(0, 2, today),
                Group(2, 1, yesterday),
                Group(3, 1, "2026-12-30"),
                Group(4, 2, "2026-12-29"),
                Group(6, 1, null),
            ),
            history.groups(),
        )
    }

    @Test fun bannerRepeatsTheHeadingEvenForOneRemainingMovement() {
        val history = history(today, today, today, yesterday, null)
        assertEquals(listOf(Group(0, 2, today)), history.groups(0, 2))
        assertEquals(listOf(Group(2, 1, today), Group(3, 1, yesterday), Group(4, 1, null)), history.groups(2, 3))
    }

    @Test fun adjacentDaysAndUndatedRowsNeverShareAHeading() {
        val history = history(today, today, yesterday, yesterday, null)
        assertEquals(listOf(Group(0, 2, today), Group(2, 2, yesterday), Group(4, 1, null)), history.groups())
        assertEquals(emptyList<Group>(), history().groups())
    }

    private data class Group(val start: Int, val size: Int, val heading: String?)

    private fun history(vararg days: String?) = days.mapIndexed { index, day ->
        GoalMovement(index, 1.toBigDecimal(), "USD", day, GoalMovementType.DEPOSIT)
    }

    private fun List<GoalMovement>.groups(start: Int = 0, count: Int = size) = buildList<Group> {
        this@groups.forEachHistoryGroup(start, count) { offset, size, day -> add(Group(offset, size, day)) }
    }
}
