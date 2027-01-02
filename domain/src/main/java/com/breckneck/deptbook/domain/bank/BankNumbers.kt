package com.breckneck.deptbook.domain.bank

import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import java.math.BigDecimal
import java.util.Currency

private val bidi = Regex("[\\u061C\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
private val grouped = Regex("[0-9]{1,3}([ ,.'٬])[0-9]{3}(?:\\1[0-9]{3})*")
private val indian = Regex("[0-9]{1,2}(?:,[0-9]{2})+,[0-9]{3}")
internal val statementCurrencyCodes by lazy {
    Currency.getAvailableCurrencies().filter { it.defaultFractionDigits == MoneyPolicy.scale(it.currencyCode) }
        .map { it.currencyCode }.toSet()
}

private val dollarCodes = setOf("USD", "CAD", "MXN", "AUD", "NZD", "SGD", "HKD")
private val symbols = mapOf(
    "R$" to "BRL", "₽" to "RUB", "€" to "EUR", "£" to "GBP", "₸" to "KZT",
    "₴" to "UAH", "₹" to "INR", "₺" to "TRY", "¥" to "JPY", "zł" to "PLN",
)

/** The currency must already be known. A lone separator is decimal, never
 * silently multiply 1.234 by a thousand for a two-decimal currency. */
fun parseBankAmount(text: String, currency: String): BigDecimal? {
    if (text.length !in 1..80 || currency !in statementCurrencyCodes) return null
    var value = DecimalInput.normalize(text.replace(bidi, "")).trim()
        .replace('\u00a0', ' ').replace('\u202f', ' ').replace('’', '\'')
    var sign: Char? = null
    if (value.startsWith('(') && value.endsWith(')')) {
        sign = '-'
        value = value.drop(1).dropLast(1).trim()
    }
    fun readSign(): Boolean {
        val leading = value.startsWith('+') || value.startsWith('-')
        val trailing = value.endsWith('+') || value.endsWith('-')
        if (!leading && !trailing) return true
        if (sign != null || leading && trailing) return false
        sign = if (leading) value.first() else value.last()
        value = if (leading) value.drop(1).trim() else value.dropLast(1).trim()
        return true
    }
    if (!readSign()) return null
    val symbol = when {
        value.startsWith(currency) || value.endsWith(currency) -> currency
        currency in dollarCodes -> "$"
        else -> symbols.entries.firstOrNull { it.value == currency }?.key
    }
    if (symbol != null) value = when {
        value.startsWith(symbol) -> value.removePrefix(symbol).trim()
        value.endsWith(symbol) -> value.removeSuffix(symbol).trim()
        else -> value
    }
    if (!readSign()) return null
    val last = value.lastIndexOfAny(charArrayOf('.', ','))
    val decimal = if (last >= 0 && value.indexOf(value[last]) == last) last else value.length
    val integer = value.substring(0, decimal)
    val fraction = value.drop(decimal)
    if (fraction.isNotEmpty() && (fraction.length !in 2..(MoneyPolicy.scale(currency) + 1) ||
            !fraction.drop(1).all { it in '0'..'9' })) return null
    if (!integer.all { it in '0'..'9' } && !grouped.matches(integer) &&
        !(currency == "INR" && indian.matches(integer))) return null
    val plain = integer.filter { it in '0'..'9' } + fraction
    return MoneyPolicy.parse(if (sign == '-') "-$plain" else plain, currency)
}

enum class DateOrder { REQUIRE_EXPLICIT, DAY_FIRST, MONTH_FIRST }
private val bankDay = Regex(
    """(\d{1,4})([./-])(\d{1,2})\2(\d{1,4})(?:[T ](?:[01]\d|2[0-3]):[0-5]\d(?::[0-5]\d(?:\.\d{1,9})?)?(?:Z|[+-]\d\d:?\d\d)?)?"""
)

/** Use the supplied calendar day even when the source provides a time and offset. */
fun parseBankDay(text: String, order: DateOrder = DateOrder.REQUIRE_EXPLICIT): String? {
    if (text.length !in 1..48) return null
    if (text.length == 10 && text[4] == '-' && text[7] == '-' &&
        text.substring(0, 4).toIntOrNull()?.let { it >= 1900 } == true &&
        text.withIndex().all { (i, c) -> i == 4 || i == 7 || c in '0'..'9' }) return LedgerDate.canonical(text)
    val (first, separator, middle, last) = bankDay.matchEntire(
        DecimalInput.normalize(text.trim().replace(bidi, ""))
    )?.destructured ?: return null
    val yearFirst = first.length == 4
    if (yearFirst && last.length > 2 || !yearFirst && (last.length != 4 || first.length > 2)) return null
    val monthFirst = !yearFirst && when (order) {
        DateOrder.MONTH_FIRST -> true
        DateOrder.DAY_FIRST -> false
        DateOrder.REQUIRE_EXPLICIT -> when {
            separator == "." || first.toInt() > 12 || first.toInt() == middle.toInt() -> false
            middle.toInt() > 12 -> true
            else -> return null
        }
    }
    val year = (if (yearFirst) first else last).toInt()
    val month = (if (monthFirst) first else middle).toInt()
    val day = when {
        yearFirst -> last
        monthFirst -> middle
        else -> first
    }.toInt()
    if (year !in 1900..9999 || month !in 1..12 || day !in 1..31) return null
    val iso = "$year-" + month.toString().padStart(2, '0') + "-" + day.toString().padStart(2, '0')
    return LedgerDate.canonical(iso)
}
