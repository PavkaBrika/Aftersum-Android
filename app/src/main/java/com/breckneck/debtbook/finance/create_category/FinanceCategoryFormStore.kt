package com.breckneck.debtbook.finance.create_category

import com.breckneck.debtbook.finance.util.matchingNames
import com.breckneck.debtbook.finance.util.nameKeys
import com.breckneck.debtbook.finance.util.preferActive
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.FinanceCategoryRepository
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import javax.inject.Inject

/** Only interactive writes: full restores must preserve legacy duplicates and their IDs. */
class FinanceCategoryFormStore @Inject constructor(
    private val categories: FinanceCategoryRepository,
    private val transaction: DataTransaction,
) {
    internal fun list(type: FinanceCategoryState): List<FinanceCategory> = categories.getFinanceCategoriesByState(type)

    internal fun save(draft: FinanceCategory, label: (FinanceCategory) -> String): Result = transaction.run {
        val current = list(draft.state)
        val original = current.firstOrNull { it.id == draft.id && !it.archived }
        check(draft.id == 0 || original != null) { "Category is no longer active" }
        if (original?.nameKeys(label) != draft.nameKeys(label) && current.matchingNames(draft, label).isNotEmpty()) {
            return@run Result.Changed(current)
        }
        if (original == null) {
            Result.Done(categories.setFinanceCategory(draft).toInt())
        } else {
            check(categories.updateActiveCategory(draft.id, draft.name, draft.color, draft.image))
            Result.Done(draft.id)
        }
    }

    internal fun select(
        draft: FinanceCategory,
        selection: FinanceCategory,
        label: (FinanceCategory) -> String,
    ): Result = transaction.run {
        val current = list(draft.state)
        val target = current.matchingNames(draft, label).preferActive().firstOrNull { it.id == selection.id }
        if (target == null || target.archived != selection.archived) return@run Result.Changed(current)
        if (target.archived) check(categories.setCategoryArchived(target.id, archived = false))
        Result.Done(target.id)
    }

    internal sealed interface Result {
        data class Done(val id: Int) : Result
        data class Changed(val categories: List<FinanceCategory>) : Result
    }
}
