package com.breckneck.debtbook.finance

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.finance.create_category.FinanceCategoryFormStore
import com.breckneck.debtbook.finance.create_category.FinanceCategoryFormStore.Result
import com.breckneck.debtbook.finance.util.GetFinanceCategoryNameInLocalLanguage
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import database.AppDataBase
import database.DataBaseFinanceCategoryStorageImpl
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import repository.FinanceCategoryRepositoryImpl
import repository.RoomDataTransaction
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class FinanceCategoryFormStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dao = AppDataBase(context).appDao()
    private val repository = FinanceCategoryRepositoryImpl(DataBaseFinanceCategoryStorageImpl(context))
    private val store = FinanceCategoryFormStore(repository, RoomDataTransaction(context))
    private val originalIds = dao.getAllFinanceCategories().map { it.id }.toSet()
    private val expense = FinanceCategoryState.EXPENSE
    private val income = FinanceCategoryState.INCOME
    private val rus = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
        setLocale(Locale.forLanguageTag("ru"))
    })
    private val localizer = GetFinanceCategoryNameInLocalLanguage()
    private val label: (FinanceCategory) -> String = { localizer.execute(it, rus) }

    @After fun cleanup() {
        dao.getAllFinanceCategories().filter { it.id !in originalIds }.forEach(dao::deleteFinanceCategory)
    }

    @Test fun newDatabaseHasFourTranslatedPresetsAndRecognizesTheirOtherLanguages() {
        val presets = store.list(expense).filter { it.preset }
        assertEquals(setOf("Транспорт", "Покупки", "Кафе и рестораны", "Связь"), presets.map(label).toSet())
        assertEquals("Shopping", label(category("Shopping")))
        assertTrue(store.save(category("Achats"), label) is Result.Changed)
        assertTrue(store.save(category("Verkehr"), label) is Result.Changed)
        assertTrue(store.save(category("Связь"), label) is Result.Changed)
        assertTrue(store.save(category("Shopping", income), label) is Result.Done)
    }

    @Test fun concurrentWritesOnlyCreateOneCategoryForAnEquivalentName() {
        val pool = Executors.newFixedThreadPool(2)
        val start = CountDownLatch(1)
        try {
            val writes = listOf("Проверка транспорта QA", "проверка\u00a0транспорта  qa").map { name ->
                pool.submit<Result> {
                    check(start.await(10, TimeUnit.SECONDS))
                    store.save(category(name), label)
                }
            }
            start.countDown()
            val results = writes.map { it.get(10, TimeUnit.SECONDS) }
            val id = results.filterIsInstance<Result.Done>().single().id
            assertTrue(results.filterIsInstance<Result.Changed>().single().categories.any { it.id == id })
            assertEquals(listOf(id), dao.getAllFinanceCategories().filter { it.id !in originalIds }.map { it.id })
        } finally {
            pool.shutdownNow()
        }
    }

    @Test fun writesCheckLocalizedNamesAndAllowTheSameNameInAnotherType() {
        assertEquals("Еда", label(category("Food")))
        val match = store.save(category(" еДа "), label) as Result.Changed
        assertTrue(match.categories.any { it.name == "Food" })
        assertTrue(store.save(category("Еда", income), label) is Result.Done)
        val changed = store.save(category("Occupied rename QA"), label) as Result.Done
        assertTrue(store.save(category("Еда").copy(id = changed.id), label) is Result.Changed)
        assertEquals("Occupied rename QA", dao.getAllFinanceCategories().single { it.id == changed.id }.name)
    }

    @Test fun archiveSelectionRechecksThatNoActiveMatchHasAppeared() {
        val draft = category("Archived transit QA")
        val archived = draft.copy(id = repository.setFinanceCategory(draft.copy(archived = true)).toInt(), archived = true)
        val active = repository.setFinanceCategory(draft).toInt()
        assertTrue(store.select(draft, archived, label) is Result.Changed)
        assertFalse(dao.isFinanceCategoryActive(archived.id))
        assertEquals(Result.Done(active), store.select(draft, draft.copy(id = active), label))
    }

    private fun category(name: String, type: FinanceCategoryState = expense) =
        FinanceCategory(name = name, state = type, color = "#DBEDCD", image = 0x1F4DA)
}
