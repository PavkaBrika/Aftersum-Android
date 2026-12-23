package com.breckneck.debtbook.finance.create_category

import com.breckneck.debtbook.finance.create_category.model.emojiGroups
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.categoryColorList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategorySuggestionsTest {
    private val suggestions = CategorySuggestions(emptyList())

    @Test fun coffeeWorksAcrossLocales() {
        listOf(" КОФЕ ", "кофейня", "Утренний кофе!", "coffee time", "Kaffee", "Café", "Starbucks").forEach {
            assertEquals(it, CategoryAppearance(0x2615, "#BCAAA4"), suggestions.suggest(it))
        }
    }

    @Test fun phrasesOutrankWordsAndStemsAreExplicit() {
        mapOf(
            "My gas station" to "⛽", "Оплата доставки еды" to "🍱", "Uber Eats" to "🍱",
            "Meine Zahnarztkosten" to "🦷", "Billet de métro" to "🚇", "Корм для кошки" to "🐱",
            "Моя футболка" to "👕", "Ремонт авто" to "🔧", "Wi-Fi" to "💻",
        ).forEach { (name, icon) -> assertEquals(name, icon.codePointAt(0), suggestions.suggest(name).image) }
        assertTrue(suggestions.suggest("Котельная").image != "🐱".codePointAt(0))
    }

    @Test fun allAliasesResolveToSelectableIconsAndColors() {
        val icons = emojiGroups.flatMap { it.icons }
        assertEquals(icons.size, icons.distinctBy { it.image }.size)
        icons.forEach { icon ->
            assertTrue(icon.color in categoryColorList)
            icon.aliases.forEach { alias ->
                assertEquals(alias, icon.image, suggestions.suggest(alias.removeSuffix("*")).image)
            }
        }
    }

    @Test fun fallbackUsesLeastUsedActiveColorAndStaysStableWhileTyping() {
        val categories = categoryColorList.mapIndexed { index, hex ->
            FinanceCategory(index, "X", FinanceCategoryState.INCOME, hex, 0x2615, archived = index == 1)
        }
        val provider = CategorySuggestions(categories)
        val result = provider.suggest("XYZ")
        assertEquals(categoryColorList[1], result.color)
        assertEquals(result, provider.suggest("xyz project"))
        assertTrue(emojiGroups.any { result.image in it.emojis })
    }
}
