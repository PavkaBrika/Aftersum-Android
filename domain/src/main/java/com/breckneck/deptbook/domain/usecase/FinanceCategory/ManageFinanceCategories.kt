package com.breckneck.deptbook.domain.usecase.FinanceCategory

import com.breckneck.deptbook.domain.model.FinanceCategoryOption
import com.breckneck.deptbook.domain.repository.FinanceCategoryRepository
import com.breckneck.deptbook.domain.util.FinanceCategoryState

class ManageFinanceCategories(private val repository: FinanceCategoryRepository) {
    fun list(state: FinanceCategoryState): List<FinanceCategoryOption> = repository.listCategoryOptions(state)

    fun update(id: Int, name: String, color: String, image: Int): Boolean =
        repository.updateActiveCategory(id, name, color, image)

    fun archive(id: Int): Boolean = repository.setCategoryArchived(id, archived = true)

    fun restore(id: Int): Boolean = repository.setCategoryArchived(id, archived = false)

    fun deleteEmpty(id: Int): Boolean = repository.deleteEmptyCategory(id)
}
