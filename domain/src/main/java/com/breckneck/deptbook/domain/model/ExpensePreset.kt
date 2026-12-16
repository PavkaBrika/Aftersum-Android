package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.FinanceCategoryState
import java.util.Locale

fun categoryNameKey(name: String): String = name.trim().split(categoryWhitespace)
    .joinToString(" ").lowercase(Locale.ROOT)

private val categoryWhitespace = Regex("[\\s\\p{Z}]+")

// The English name is the portable value in Room and backups. Only tagged rows
// use these translations, so a custom category called "Shopping" stays verbatim.
enum class ExpensePreset(
    val english: String,
    private val ru: String,
    private val de: String,
    private val fr: String,
    val color: String,
    val image: Int,
    vararg aliases: String,
) {
    TRANSPORT("Transport", "Транспорт", "Verkehr", "Transports", "#90CAF9", 0x1F68C, "Transportation"),
    SHOPPING("Shopping", "Покупки", "Einkäufe", "Achats", "#F48FB1", 0x1F6CD, "Einkaufen"),
    DINING(
        "Cafés and restaurants", "Кафе и рестораны", "Cafés und Restaurants", "Cafés et restaurants",
        "#FFCC80", 0x1F37D, "Cafes and restaurants", "Cafes & restaurants", "Cafés & restaurants",
        "Cafes und Restaurants", "Cafes et restaurants",
    ),
    COMMUNICATIONS("Communications", "Связь", "Kommunikation", "Communications", "#80DEEA", 0x1F4F1);

    val keys: Set<String> = listOf(english, ru, de, fr, *aliases).mapTo(mutableSetOf(), ::categoryNameKey)

    fun label(language: String): String = when (language) {
        "ru" -> ru
        "de" -> de
        "fr" -> fr
        else -> english
    }
}

fun FinanceCategory.expensePreset(): ExpensePreset? =
    if (preset && state == FinanceCategoryState.EXPENSE) ExpensePreset.entries.find { it.english == name } else null
