package com.breckneck.deptbook.domain.backup

import com.breckneck.deptbook.domain.model.AppDataLists

enum class BackupSection { FINANCES, DEBTS, GOALS, PLANS }

/** Both inputs have unique record IDs. Keep links and compare each row, even if totals match. */
private inline fun <T> List<T>.matches(other: List<T>, normalize: (T) -> T): Boolean {
    if (size != other.size) return false
    val remaining = mapTo(HashSet(size), normalize)
    return other.all { remaining.remove(normalize(it)) }
}

fun AppDataLists.differencesFrom(copy: AppDataLists): Set<BackupSection> = buildSet {
    if (!financeList.matches(copy.financeList) { it.copy(sum = it.sum.stripTrailingZeros()) } ||
        !financeCategoryList.matches(copy.financeCategoryList) { it.copy(isChecked = false) }
    ) add(BackupSection.FINANCES)

    if (!humanList.matches(copy.humanList) {
            it.copy(photo = null, sumDebt = it.sumDebt.stripTrailingZeros(),
                openingAdjustment = it.openingAdjustment.stripTrailingZeros())
        } || !debtList.matches(copy.debtList) {
            it.copy(sum = it.sum.stripTrailingZeros(), reminderMinute = null,
                reminderToken = null, reminderDelivered = false)
        } || !journalEntryList.matches(copy.journalEntryList) { it.copy(amount = it.amount.stripTrailingZeros()) }
    ) add(BackupSection.DEBTS)

    if (!goalList.matches(copy.goalList) {
            it.copy(photoPath = null, sum = it.sum.stripTrailingZeros(), savedSum = it.savedSum.stripTrailingZeros(),
                openingAdjustment = it.openingAdjustment.stripTrailingZeros())
        } || !goalDepositList.matches(copy.goalDepositList) { it.copy(sum = it.sum.stripTrailingZeros()) }
    ) add(BackupSection.GOALS)

    if (!expenseLimits.matches(copy.expenseLimits) { it.copy(amount = it.amount.stripTrailingZeros()) } ||
        !loanChecks.matches(copy.loanChecks) { it } || goalSplitRule != copy.goalSplitRule ||
        !workOrders.matches(copy.workOrders) { it } || !orderLinks.matches(copy.orderLinks) { it }
    ) add(BackupSection.PLANS)
}
