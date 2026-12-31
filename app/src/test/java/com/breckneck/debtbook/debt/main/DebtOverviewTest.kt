package com.breckneck.debtbook.debt.main

import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.HumanDomain
import com.breckneck.deptbook.domain.util.Filter
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

class DebtOverviewTest {
    @Test fun countsOnlyOpenLoansInEachVisibleDirection() {
        val people = listOf(
            HumanDomain(1, "Rita", BigDecimal.ZERO, "EUR"),
            HumanDomain(2, "Rita", BigDecimal("-20.01"), "USD"),
            HumanDomain(3, "Alex", BigDecimal.TEN, "EUR"),
            HumanDomain(4, "Lee", BigDecimal.ZERO, "GBP"),
        )
        fun loan(id: Int, owner: Int, sum: String) =
            DebtDomain(id, sum.toBigDecimal(), owner, null, "2026-12-28", recordedAsLoan = true)
        val rows = listOf(
            loan(1, 1, "10"), loan(2, 1, "-10"), loan(3, 2, "-20.01"), loan(4, 3, "10"),
            loan(5, 4, "15"), loan(6, 4, "-15").copy(repaymentOfId = 5, recordedAsLoan = false, operationId = "overview-payment"),
            loan(7, 4, "5").copy(recordedAsLoan = false),
        )
        val overview = DebtOverview(people, rows, emptyMap())
        assertEquals(mapOf("EUR" to 3, "USD" to 1), overview.openLoanCounts(Filter.ALL))
        assertEquals(mapOf("EUR" to 2), overview.openLoanCounts(Filter.POSITIVE))
        assertEquals(mapOf("EUR" to 1, "USD" to 1), overview.openLoanCounts(Filter.NEGATIVE))
    }
}
