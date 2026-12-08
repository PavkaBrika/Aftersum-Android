package com.breckneck.deptbook.domain.backup

import com.breckneck.deptbook.domain.model.AppDataLists

/** Positive evidence that a section has already been used, even if its records were deleted. */
data class FirstEntryHistory(
    val finances: Boolean = false,
    val debts: Boolean = false,
    val goals: Boolean = false,
) {
    fun merge(other: FirstEntryHistory) = FirstEntryHistory(
        finances = finances || other.finances,
        debts = debts || other.debts,
        goals = goals || other.goals,
    )

    val hasAny: Boolean get() = finances || debts || goals

    companion object {
        fun fromData(data: AppDataLists) = FirstEntryHistory(
            finances = data.financeList.isNotEmpty(),
            debts = data.humanList.isNotEmpty(),
            goals = data.goalList.isNotEmpty(),
        )
    }
}
