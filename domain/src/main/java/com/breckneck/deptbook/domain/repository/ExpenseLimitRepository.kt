package com.breckneck.deptbook.domain.repository

import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.LimitProgress
import com.breckneck.deptbook.domain.util.LedgerDate

interface ExpenseLimitRepository {
    fun limits(): List<ExpenseLimit>
    fun saveLimit(limit: ExpenseLimit)
    fun removeLimit(limit: ExpenseLimit)
    fun progress(day: String = LedgerDate.today()): List<LimitProgress>
    fun progress(categoryId: Int, currency: String, day: String, excludeFinanceId: Int? = null): LimitProgress?
}
