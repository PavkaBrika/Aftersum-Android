package com.breckneck.debtbook.finance.create_category

import com.breckneck.debtbook.finance.create_category.model.CategoryIcon
import com.breckneck.debtbook.finance.create_category.model.emojiGroups
import com.breckneck.debtbook.finance.util.categoryNameKey
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.categoryColorList
import java.text.Normalizer

internal data class CategoryAppearance(val image: Int, val color: String)

// The form loads categories of one direction only. Compute palette usage once per load.
internal class CategorySuggestions(categories: List<FinanceCategory>) {
    private val availableColors: List<String>

    init {
        val usage = categories.filterNot { it.archived }.groupingBy { it.color.uppercase() }.eachCount()
        val minimum = categoryColorList.minOf { usage[it] ?: 0 }
        availableColors = categoryColorList.filter { (usage[it] ?: 0) == minimum }
    }

    fun suggest(name: String): CategoryAppearance {
        val key = searchKey(name)
        val icon = match(key)
        if (icon != null) return CategoryAppearance(icon.image, icon.color)

        // Keep the preview stable as the user continues typing an unknown name.
        val seed = key.ifEmpty { name.trim() }.firstOrNull()?.code ?: 0
        return CategoryAppearance(neutral[seed % neutral.size], availableColors[seed % availableColors.size])
    }

    private companion object {
        val neutral = listOf(0x2B50, 0x2764, 0x1F4DD, 0x1F4A1)
        val separators = Regex("[^\\p{L}\\p{N}]+")
        val accents = Regex("\\p{M}+")
        fun searchKey(value: String): String = Normalizer.normalize(categoryNameKey(value), Normalizer.Form.NFD)
            .replace(accents, "").replace(separators, " ").trim()

        val terms = buildMap<String, CategoryIcon> {
            for (group in emojiGroups) for (icon in group.icons) for (alias in icon.aliases) {
                put(searchKey(alias) + if (alias.endsWith('*')) "*" else "", icon)
            }
        }
        val stems = terms.filterKeys { it.endsWith('*') }
            .mapKeys { it.key.dropLast(1) }
            .entries.sortedByDescending { it.key.length }
            .groupBy { it.key.first() }
        val maxWords = terms.keys.maxOf { term -> term.count { it == ' ' } + 1 }

        fun match(key: String): CategoryIcon? {
            terms[key]?.let { return it }
            val words = key.split(' ')
            for (size in minOf(maxWords, words.size) downTo 2) {
                for (start in 0..words.size - size) {
                    terms[words.subList(start, start + size).joinToString(" ")]?.let { return it }
                }
            }
            words.firstNotNullOfOrNull { terms[it] }?.let { return it }
            for (word in words) {
                stems[word.firstOrNull()]?.firstOrNull { word.startsWith(it.key) }?.let { return it.value }
            }
            return null
        }
    }
}
