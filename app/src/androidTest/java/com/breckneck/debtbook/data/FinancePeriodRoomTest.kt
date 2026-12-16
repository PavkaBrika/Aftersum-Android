package com.breckneck.debtbook.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import database.AppDataBase
import entity.FinanceCategoryData
import entity.FinanceData
import java.math.BigDecimal
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Test
import util.FinanceCategoryStateData

class FinancePeriodRoomTest {
    @Test fun periodIncludesBoundariesAndLegacyRowsButCurrenciesCoverAllHistory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build()
        try {
            val dao = db.appDao()
            dao.insertFinanceCategory(FinanceCategoryData(
                1, "Food", FinanceCategoryStateData.EXPENSE, "#ffffff", 1, archived = true,
            ))
            fun row(id: Int, day: String?, currency: String = "RUB") =
                FinanceData(id, BigDecimal.ONE, Date(0), null, 1, currency, day)

            dao.insertAllFinances(listOf(
                row(1, "2024-02-28", "EUR"),
                row(2, "2024-02-29"),
                row(3, "2024-03-01"),
                row(4, "2024-03-02", "USD"),
                row(5, null),
            ))

            val period = dao.financePeriodRows("2024-02-29", "2024-03-01")
            assertEquals(listOf(2, 3, 5), period.map { it.id }.sorted())
            assertEquals(listOf("EUR", "RUB", "USD"), dao.financeCurrencies())
            assertEquals(5, dao.getAllFinanceCategoriesWithFinances().single().financeDataList.size)
        } finally {
            db.close()
        }
    }
}
