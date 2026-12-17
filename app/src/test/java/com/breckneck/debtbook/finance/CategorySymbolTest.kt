package com.breckneck.debtbook.finance

import com.breckneck.deptbook.domain.model.ExpensePreset
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CategorySymbolTest {
    @Test fun legacyCategoryKeepsCustomArtworkAndNamesakes() {
        val food = FinanceCategory(6, "Food", FinanceCategoryState.EXPENSE, "#C5E1A5", 0x1F37D)
        assertNotNull(food.defaultSymbol())
        assertNull(food.copy(name = "Lunch").defaultSymbol())
        assertNull(food.copy(id = 17).defaultSymbol())
        assertNull(food.copy(image = 0x1F372).defaultSymbol())
        assertNull(food.copy(color = "#FFF59D").defaultSymbol())
        assertNull(food.copy(state = FinanceCategoryState.INCOME).defaultSymbol())
    }

    @Test fun onlyUntouchedTaggedPresetsUseSymbols() {
        for (preset in ExpensePreset.entries) {
            val category = FinanceCategory(
                24, preset.english, FinanceCategoryState.EXPENSE, preset.color, preset.image, preset = true,
            )
            assertNotNull(category.defaultSymbol())
            assertNull(category.copy(preset = false).defaultSymbol())
            assertNull(category.copy(image = 0x1F372).defaultSymbol())
            assertNull(category.copy(color = "#000000").defaultSymbol())
        }
    }
}
