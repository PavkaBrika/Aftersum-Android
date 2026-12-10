package com.breckneck.debtbook.finance.create

import android.content.Context
import com.breckneck.debtbook.finance.util.GetFinanceCategoryNameInLocalLanguage
import com.breckneck.debtbook.finance.util.matchingNames
import com.breckneck.debtbook.finance.util.nameKeys
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryOption
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.FinanceCategoryRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

internal class FinanceCategoryDuplicates @Inject constructor(
    private val categories: FinanceCategoryRepository,
    private val transaction: DataTransaction,
    @ApplicationContext private val context: Context,
) {
    private val localizer = GetFinanceCategoryNameInLocalLanguage()

    fun label(category: FinanceCategory): String = localizer.execute(category.name, category.state, context)

    fun describe(options: List<FinanceCategoryOption>): List<FinanceCategoryOption> {
        val keys = options.associate { option -> option.category.id to option.category.nameKeys(::label) }
        val counts = keys.values.flatten().filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
        return options.map { option ->
            if (keys.getValue(option.category.id).any { (counts[it] ?: 0) > 1 }) {
                option.copy(duplicateHistory = categories.categoryHistory(option.category.id))
            } else option
        }
    }

    fun merge(source: FinanceCategoryOption, target: FinanceCategory): Boolean = transaction.run {
        val category = source.category
        val expected = source.duplicateHistory ?: return@run false
        val current = categories.getFinanceCategoriesByState(category.state)
        if (category !in current || target !in current.matchingNames(category, ::label)) return@run false
        categories.mergeCategoryHistory(category.id, target.id, expected.count)
    }
}
