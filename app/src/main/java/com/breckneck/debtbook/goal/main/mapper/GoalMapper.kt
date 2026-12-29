package com.breckneck.debtbook.goal.main.mapper

import com.breckneck.debtbook.common.MoneyRegion
import com.breckneck.debtbook.goal.main.model.GoalUi
import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyDisplay
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.nextDown

fun Goal.toUi(): GoalUi {
    val reached = savedSum >= sum
    val fraction = when {
        reached -> BigDecimal.ONE
        savedSum.signum() <= 0 -> BigDecimal.ZERO
        else -> savedSum.divide(sum, 16, RoundingMode.DOWN)
    }
    return GoalUi(
        goalId = id,
        name = name,
        photoPath = photoPath?.takeIf { File(it).isFile },
        totalValue = sum,
        currency = currency,
        isReached = reached,
        deadline = presentationGoalDate?.let(LedgerDate::fromDate),
        creationDate = LedgerDate.fromDate(creationDate),
        isOverdue = isPastGoalDay,
        percent = fraction.movePointRight(2).toInt(),
        savedValue = savedSum,
        progress = if (reached) 1f else fraction.toFloat().coerceAtMost(1f.nextDown()),
    )
}

internal fun BigDecimal.formatGoalMoney(code: String, showPlus: Boolean = false, exact: Boolean = true): String =
    MoneyDisplay.withSymbol(this, code, MoneyRegion.locale, signed = showPlus, exact = exact)
