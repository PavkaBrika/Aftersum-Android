package com.breckneck.debtbook.finance.csv

import com.breckneck.debtbook.finance.util.matchingNames
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.repository.FinanceCategoryRepository
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class LocalizedCategoryImportTest {
    @Test fun positiveIncomeAndNegativeExpenseStaySeparate() {
        val csv = parseFinanceCsv("date,amount,currency,category\n2026-05-01,500,EUR,Łucja\n2026-05-02,-125,EUR,Łucja")
        val preview = CsvCurrencyPreview(csv.operations)
        assertEquals(1, preview.incomeCount)
        assertEquals(1, preview.expenseCount)
        assertEquals(0, (preview.incomeTotal - preview.expenseTotal).compareTo(375.toBigDecimal()))
    }

    @Test fun localizedPresetAndPortableNameResolveToSameId() {
        val preset = FinanceCategory(77, "Shopping", FinanceCategoryState.EXPENSE, "#FFFFFF", 0, preset = true)
        val categories = mock<FinanceCategoryRepository>()
        whenever(categories.getAllFinanceCategories()).thenReturn(listOf(preset))
        val csv = parseFinanceCsv("date,amount,currency,category\n2026-05-01,-5,EUR,Compras\n2026-05-02,-6,EUR,Shopping")
        for (label in listOf("Compras", "Shopping", "Zakupy", "Belanja", "खरीदारी", "Compras")) {
            val importer = FinanceCsvImport(mock(), categories, mock()) { if (it.preset) label else it.name }
            val preview = importer.preview("test.csv", csv)
            assertTrue(preview.newCategories.isEmpty())
            assertEquals(listOf(77, 77), preview.resolvedCategories(emptyMap()).values.map { it?.id })
            assertEquals("Shopping", preset.name)
        }
    }

    @Test fun secondWaveLabelsResolveToThePresetInEnglish() {
        val preset = FinanceCategory(77, "Shopping", FinanceCategoryState.EXPENSE, "#FFFFFF", 0, preset = true)
        val categories = mock<FinanceCategoryRepository>()
        whenever(categories.getAllFinanceCategories()).thenReturn(listOf(preset))
        val importer = FinanceCsvImport(mock(), categories, mock()) { it.name }
        val labels = listOf("التسوّق", "購物", "買い物", "쇼핑", "Winkelen", "Ostokset", "Nákupy")
        val rows = labels.joinToString("\n") { "2026-05-01,-5,EUR,$it" }
        val preview = importer.preview("test.csv", parseFinanceCsv("date,amount,currency,category\n$rows"))
        assertTrue(preview.newCategories.isEmpty())
        assertEquals(List(labels.size) { preset }, preview.resolvedCategories(emptyMap()).values.toList())
    }

    @Test fun turkishCasingMatchesThePresetInCsvAndTheCategoryForm() {
        val preset = FinanceCategory(91, "Communications", FinanceCategoryState.EXPENSE, "#FFFFFF", 0, preset = true)
        val categories = mock<FinanceCategoryRepository>()
        whenever(categories.getAllFinanceCategories()).thenReturn(listOf(preset))
        val importer = FinanceCsvImport(mock(), categories, mock()) { it.name }
        for (name in listOf("İletişim", "iletişim", "İLETİŞİM", "İleTİşim")) {
            val csv = parseFinanceCsv("date,amount,currency,category\n2026-05-01,-5,EUR,$name")
            val preview = importer.preview("test.csv", csv)
            assertEquals(name, preset, preview.resolvedCategories(emptyMap()).values.single())
            val draft = preset.copy(id = 0, name = name, preset = false)
            assertEquals(name, listOf(preset), listOf(preset).matchingNames(draft) { it.name })
        }
        val custom = preset.copy(name = "Kır", preset = false)
        assertTrue(listOf(custom).matchingNames(custom.copy(id = 0, name = "Kir")) { it.name }.isEmpty())
    }

    @Test fun customCategoryAndTranslatedPresetRequireAnExplicitChoice() {
        val preset = FinanceCategory(77, "Shopping", FinanceCategoryState.EXPENSE, "#FFFFFF", 0, preset = true)
        val custom = preset.copy(id = 78, name = "Compras", preset = false, archived = true)
        val income = custom.copy(id = 79, state = FinanceCategoryState.INCOME)
        val categories = mock<FinanceCategoryRepository>()
        whenever(categories.getAllFinanceCategories()).thenReturn(listOf(preset, custom, income))
        val importer = FinanceCsvImport(mock(), categories, mock()) { it.name }
        val csv = parseFinanceCsv("date,amount,currency,category\n2026-05-01,-5,EUR,Compras")
        val key = csv.operations.single().category
        val preview = importer.preview("test.csv", csv)
        assertEquals(listOf(preset, custom), preview.categories.getValue(key).map { it.category })
        assertFalse(preview.canAdd(emptyMap()))
        for (option in listOf(preset, custom)) {
            val choices = mapOf(key to option.id)
            assertTrue(preview.canAdd(choices))
            assertEquals(option, preview.resolvedCategories(choices).getValue(key))
        }
        val draft = custom.copy(id = 0, name = "Shopping")
        assertTrue(listOf(custom).matchingNames(draft) { it.name }.isEmpty())
    }
}
