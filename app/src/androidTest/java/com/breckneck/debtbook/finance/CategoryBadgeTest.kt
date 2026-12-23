package com.breckneck.debtbook.finance

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.deptbook.domain.model.ExpensePreset
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import org.junit.Rule
import org.junit.Test

class CategoryBadgeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun originalAndEditedCategoriesShowTheirStoredEmoji() {
        val food = FinanceCategory(6, "Food", FinanceCategoryState.EXPENSE, "#C5E1A5", 0x1F37D)
        val income = FinanceCategory(8, "Salary", FinanceCategoryState.INCOME, "#EF9A9A", 0x1F4B5)
        val category = mutableStateOf(food)
        compose.setContent {
            DebtBookTheme {
                Column {
                    CategoryBadge(category.value)
                    CategoryBadge(income)
                }
            }
        }
        compose.onNodeWithText(categoryGlyph(food.image)).assertIsDisplayed()
        compose.onNodeWithText("💵").assertIsDisplayed()
        compose.runOnIdle { category.value = food.copy(name = "Lunch", image = 0x1F372, color = "#FFF59D") }
        compose.onNodeWithText("🍲").assertIsDisplayed()
        compose.onNodeWithText(categoryGlyph(food.image)).assertDoesNotExist()
    }

    @Test fun presetsUseTheSameEmojiAsThePicker() {
        compose.setContent {
            DebtBookTheme {
                Column {
                    ExpensePreset.entries.forEachIndexed { index, preset ->
                        CategoryBadge(FinanceCategory(
                            24 + index, preset.english, FinanceCategoryState.EXPENSE,
                            preset.color, preset.image, preset = true,
                        ))
                    }
                }
            }
        }
        for (preset in ExpensePreset.entries) {
            compose.onNodeWithText(categoryGlyph(preset.image)).assertIsDisplayed()
        }
    }
}
