package com.breckneck.debtbook.finance.util

import com.breckneck.deptbook.domain.model.FinanceCategory
import java.util.Locale

internal fun categoryNameKey(name: String): String = name.trim().split(categoryWhitespace)
    .joinToString(" ").lowercase(Locale.ROOT)

private val categoryWhitespace = Regex("[\\s\\p{Z}]+")

internal fun FinanceCategory.nameKeys(label: (FinanceCategory) -> String): Set<String> =
    setOf(categoryNameKey(name), categoryNameKey(label(this)))

internal fun List<FinanceCategory>.matchingNames(
    candidate: FinanceCategory,
    label: (FinanceCategory) -> String,
): List<FinanceCategory> {
    val keys = candidate.nameKeys(label)
    if (keys.all { it.isEmpty() }) return emptyList()
    return filter { other ->
        other.id != candidate.id && other.state == candidate.state && other.nameKeys(label).any { it in keys }
    }.sortedBy { it.id }
}

internal fun List<FinanceCategory>.preferActive(): List<FinanceCategory> =
    filterNot { it.archived }.ifEmpty { this }
