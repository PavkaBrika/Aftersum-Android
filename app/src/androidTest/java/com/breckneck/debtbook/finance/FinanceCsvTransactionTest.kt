package com.breckneck.debtbook.finance

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.finance.csv.financeCsvTemplate
import com.breckneck.debtbook.finance.csv.CsvCommit
import com.breckneck.debtbook.finance.csv.FinanceCsvImport
import com.breckneck.debtbook.finance.csv.parseFinanceCsv
import com.breckneck.debtbook.finance.util.GetFinanceCategoryNameInLocalLanguage
import com.breckneck.deptbook.domain.model.ExpensePreset
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.categoryNameKey
import com.breckneck.deptbook.domain.repository.FinanceRepository
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import database.DataBaseFinanceCategoryStorageImpl
import database.DataBaseFinanceStorageImpl
import entity.FinanceCategoryData
import entity.FinanceData
import org.junit.Assert.*
import org.junit.Test
import org.xmlpull.v1.XmlPullParser
import repository.FinanceCategoryRepositoryImpl
import repository.FinanceRepositoryImpl
import repository.RoomDataTransaction
import util.FinanceCategoryStateData
import java.util.Locale

class FinanceCsvTransactionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dao get() = AppDataBase(context).appDao()
    private val finances = FinanceRepositoryImpl(DataBaseFinanceStorageImpl(context))
    private val categories = FinanceCategoryRepositoryImpl(DataBaseFinanceCategoryStorageImpl(context))
    private val transaction = RoomDataTransaction(context)

    @Test fun everyLocalizedPresetHasAnUnambiguousImportKey() {
        val names = GetFinanceCategoryNameInLocalLanguage()
        context.resources.getXml(R.xml.locales_config).use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG || xml.name != "locale") continue
                val tag = xml.getAttributeValue("http://schemas.android.com/apk/res/android", "name")
                val locale = Locale.forLanguageTag(tag)
                val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
                val localized = context.createConfigurationContext(config)
                for (preset in ExpensePreset.entries) {
                    val category = FinanceCategory(
                        77, preset.english, FinanceCategoryState.EXPENSE, preset.color, preset.image, preset = true,
                    )
                    val label = names.execute(category, localized)
                    for (text in setOf(label, label.lowercase(locale), label.uppercase(locale))) {
                        val key = categoryNameKey(text)
                        assertEquals("$tag: $text", listOf(preset), ExpensePreset.entries.filter { key in it.keys })
                    }
                }
            }
        }
    }

    @Test fun failedAppendRollsBackCategoriesAndTransactionsAcrossCurrencies() {
        val originalCategories = dao.getAllFinanceCategories()
        val originalRows = dao.getAllFinances()
        val failingFinances = object : FinanceRepository by finances {
            override fun appendHistoricalFinances(finances: List<Finance>) {
                this@FinanceCsvTransactionTest.finances.appendHistoricalFinances(finances.distinctBy { it.currency })
                assertEquals(setOf("UGX", "USD"), finances.map { it.currency }.toSet())
                error("Simulated interrupted import")
            }
        }
        val importer = FinanceCsvImport(failingFinances, categories, transaction, context)
        val preview = importer.preview("october.csv", parseFinanceCsv(financeCsvTemplate("UGX")))
        assertTrue(preview.canAdd(emptyMap()))
        assertThrows(IllegalStateException::class.java) { importer.add(preview, emptyMap()) }
        assertEquals(originalCategories, dao.getAllFinanceCategories())
        assertEquals(originalRows, dao.getAllFinances())
    }

    @Test fun savesNewCategoriesWithThePreviewColorsAndIcons() {
        val originals = dao.getAllFinanceCategories().map { it.id }.toSet()
        val importer = FinanceCsvImport(finances, categories, transaction, context)
        try {
            val csv = parseFinanceCsv(
                """date,amount,currency,category
                    |2026-05-01,-5,CHF,Preview Bikes
                    |2026-05-02,-6,CHF,Preview Trains
                """.trimMargin(),
            )
            val preview = importer.preview("travel.csv", csv)
            val expected = preview.newCategories.values.associate { it.name to (it.color to it.image) }
            assertEquals(2, expected.values.toSet().size)
            assertTrue(importer.add(preview, emptyMap()) is CsvCommit.Saved)
            val saved = dao.getAllFinanceCategories().filter { it.id !in originals }
                .associate { it.name to (it.color to it.image) }
            assertEquals(expected, saved)
        } finally {
            dao.getAllFinanceCategories().filter { it.id !in originals }.forEach(dao::deleteFinanceCategory)
        }
    }

    @Test fun doesNotCreateANewHistoryForCaseAndSpaceVariants() {
        val originals = dao.getAllFinanceCategories().map { it.id }.toSet()
        val importer = FinanceCsvImport(finances, categories, transaction, context)
        try {
            val csv = parseFinanceCsv(
                """date,amount,currency,category
                    |2026-05-01,-5,CHF,Transit CSV QA
                    |2026-05-02,-6,CHF,transit  csv qa
                """.trimMargin(),
            )
            val preview = importer.preview("transit.csv", csv)
            assertEquals(1, preview.newCategoryIds.size)
            assertTrue(importer.add(preview, emptyMap()) is CsvCommit.Saved)
            val saved = dao.getAllFinanceCategories().single { it.id !in originals }
            assertEquals("Transit CSV QA", saved.name)
            assertEquals(2, dao.getAllFinances().count { it.financeCategoryId == saved.id })
        } finally {
            dao.getAllFinanceCategories().filter { it.id !in originals }.forEach(dao::deleteFinanceCategory)
        }
    }

    @Test fun requiresOneCategoryChoiceForRowsOnAnExistingDate() {
        val originals = dao.getAllFinanceCategories().map { it.id }.toSet()
        val importer = FinanceCsvImport(finances, categories, transaction, context)
        try {
            val category = FinanceCategoryData(0, "CSV Test Coffee", FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x2615)
            val id = dao.insertFinanceCategory(category).toInt()
            val archived = dao.insertFinanceCategory(category.copy(archived = true)).toInt()
            val csv = parseFinanceCsv(
                """date,amount,currency,category
                    |2026-04-01,-5,NOK,CSV Test Coffee
                    |2026-04-01,-5,NOK,CSV Test Coffee
                """.trimMargin(),
            )
            val preview = importer.preview("coffee.csv", csv)
            val key = csv.operations.first().category
            assertFalse(preview.canAdd(emptyMap()))
            assertEquals(listOf(id, archived), preview.categories.getValue(key).map { it.category.id })
            val choices = mapOf(key to archived)
            assertTrue(preview.canAdd(choices))

            val sameDay = "2026-04-01"
            dao.insertFinance(FinanceData(
                0, 1.toBigDecimal(), requireNotNull(LedgerDate.localDate(sameDay)), null, id, "NOK",
            ))
            val existing = dao.getAllFinances().single { it.financeCategoryId == id }

            assertTrue(importer.add(preview, choices) is CsvCommit.Saved)
            assertEquals(listOf(existing), dao.getAllFinances().filter { it.financeCategoryId == id })
            assertEquals(
                listOf(sameDay, sameDay),
                dao.getAllFinances().filter { it.financeCategoryId == archived }.map { it.calendarDay },
            )
            assertFalse(dao.isFinanceCategoryActive(archived))
        } finally {
            dao.getAllFinanceCategories().filter { it.id !in originals }.forEach(dao::deleteFinanceCategory)
        }
    }
}
