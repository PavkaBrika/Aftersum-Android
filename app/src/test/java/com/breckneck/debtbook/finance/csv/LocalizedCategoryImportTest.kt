package com.breckneck.debtbook.finance.csv

import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.repository.FinanceCategoryRepository
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import org.junit.Assert.assertEquals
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
        for (label in listOf("Compras", "Zakupy", "Belanja", "खरीदारी", "التسوّق", "購物", "買い物",
            "쇼핑", "Winkelen", "Ostokset", "Nákupy")) {
            val importer = FinanceCsvImport(mock(), categories, mock()) { if (it.preset) label else it.name }
            val csv = parseFinanceCsv("date,amount,currency,category\n2026-05-01,-5,EUR,$label\n2026-05-02,-6,EUR,Shopping")
            val preview = importer.preview("test.csv", csv)
            assertTrue(preview.newCategories.isEmpty())
            assertEquals(listOf(77, 77), preview.resolvedCategories(emptyMap()).values.map { it?.id })
            assertEquals("Shopping", preset.name)
        }
    }
}
