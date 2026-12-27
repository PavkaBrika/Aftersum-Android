package com.breckneck.deptbook.domain.util

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

object MoneyDisplay {
    // DecimalFormat is mutable. Cache just the last locale and currency on each worker.
    private class Formatter(val locale: Locale, val code: String) {
        val number = NumberFormat.getNumberInstance(locale) as DecimalFormat
        val money = NumberFormat.getCurrencyInstance(locale) as DecimalFormat
        val known = runCatching { Currency.getInstance(code) }.getOrNull()
        init {
            if (known != null) money.currency = known
        }
        val currencySymbol = money.decimalFormatSymbols.currencySymbol
    }

    private val formatters = ThreadLocal<Formatter>()
    private enum class UnitStyle { NONE, SYMBOL, CODE }

    /** [suffixStart] includes the space before a trailing currency. Prefixes stay in the text layer. */
    data class Label(val text: String, val suffixStart: Int = text.length)

    fun format(value: BigDecimal, currency: String, locale: Locale = Locale.getDefault()): String =
        render(value, currency, locale, UnitStyle.NONE, exact = false, signed = false).text

    /** Ledger rows and their remaining amounts can contain extra decimal places from older versions. */
    fun formatExact(value: BigDecimal, currency: String, locale: Locale = Locale.getDefault()): String =
        render(value, currency, locale, UnitStyle.NONE, exact = true, signed = false).text

    fun withSymbol(value: BigDecimal, currency: String, locale: Locale, signed: Boolean = false, exact: Boolean = false): String =
        symbolLabel(value, currency, locale, signed, exact).text

    fun symbolLabel(value: BigDecimal, currency: String, locale: Locale, signed: Boolean = false, exact: Boolean = false): Label =
        render(value, currency, locale, UnitStyle.SYMBOL, exact, signed)

    fun withCode(value: BigDecimal, currency: String, locale: Locale, signed: Boolean = false): String =
        render(value, currency, locale, UnitStyle.CODE, exact = true, signed).text

    private fun render(
        value: BigDecimal, code: String, locale: Locale, unit: UnitStyle, exact: Boolean, signed: Boolean,
    ): Label {
        val amount = if (exact) value else MoneyPolicy.rounded(value, code)
        val decimals = amount.stripTrailingZeros().scale()
        val scale = if (decimals > 0) maxOf(decimals, MoneyPolicy.scale(code)) else 0
        val formatter = formatters.get()?.takeIf { it.locale == locale && it.code == code }
            ?: Formatter(locale, code).also(formatters::set)
        val format = if (unit == UnitStyle.NONE) formatter.number else formatter.money
        if (format.maximumFractionDigits != scale || format.minimumFractionDigits != scale) {
            format.maximumFractionDigits = scale
            format.minimumFractionDigits = scale
        }
        // Android 11's ICU rejects java.text.NumberFormat.Field.CURRENCY for BigDecimal.
        val buffer = StringBuilder(format.format(amount))
        var suffixLength = 0
        if (unit != UnitStyle.NONE) {
            val label = when {
                unit == UnitStyle.CODE || formatter.known == null -> code
                code == "RUB" -> "₽"
                else -> formatter.known.getSymbol(locale)
            }
            val symbol = formatter.currencySymbol
            val start = buffer.indexOf(symbol)
            if (start >= 0 && symbol.isNotEmpty()) {
                val end = start + symbol.length
                // Codes adjacent to digits require a space even in locales with a tight symbol prefix.
                val left = label.firstOrNull()?.isLetter() == true && buffer.getOrNull(start - 1)?.isDigit() == true
                val right = label.lastOrNull()?.isLetter() == true && buffer.getOrNull(end)?.isDigit() == true
                buffer.replace(start, end, (if (left) "\u00a0" else "") + label + (if (right) "\u00a0" else ""))
                // Split before the whole symbol, including symbols that contain digits.
                var split = start
                while (split > 0 && buffer[split - 1].isWhitespace()) split--
                if (split > 0 && buffer[split - 1].isDigit()) suffixLength = buffer.length - split
            }
        }
        if (signed && amount.signum() > 0) buffer.insert(0, '+')
        val text = buffer.toString().replace(' ', '\u00a0')
        val result = if (locale.usesIndianGrouping()) indianGroups(text, format) else text
        return Label(result, result.length - suffixLength)
    }

    private fun indianGroups(text: String, format: DecimalFormat): String {
        // java.text on the JVM has no secondary grouping size. Android ICU may already have grouped it.
        val separator = format.decimalFormatSymbols.groupingSeparator
        val first = text.indexOfFirst(Char::isDigit)
        val end = text.lastIndexOf(separator)
        if (end <= first + 2) return text
        val prefix = text.substring(first, end).filter(Char::isDigit)
        val grouped = prefix.reversed().chunked(2).joinToString(separator.toString()).reversed()
        return text.take(first) + grouped + text.substring(end)
    }
}

internal fun Locale.usesIndianGrouping() = country == "IN" || (language == "hi" && country.isEmpty())
