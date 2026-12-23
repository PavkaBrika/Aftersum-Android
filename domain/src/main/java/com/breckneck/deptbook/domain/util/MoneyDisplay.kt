package com.breckneck.deptbook.domain.util

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

object MoneyDisplay {
    // DecimalFormat is mutable. Keep at most one locale per worker and reset both scale limits.
    private class Formatter(val locale: Locale) {
        val number = DecimalFormat("#,##0", DecimalFormatSymbols(locale).apply { groupingSeparator = ' ' })
    }

    private val formatters = ThreadLocal<Formatter>()

    fun format(value: BigDecimal, currency: String, locale: Locale = Locale.getDefault()): String {
        val rounded = MoneyPolicy.rounded(value, currency)
        return formatDecimal(rounded, rounded.scale(), locale)
    }

    /** Ledger rows and their remaining amounts can contain extra decimal places from older versions. */
    fun formatExact(value: BigDecimal, currency: String, locale: Locale = Locale.getDefault()): String {
        val fractionDigits = maxOf(value.stripTrailingZeros().scale(), MoneyPolicy.scale(currency))
        return formatDecimal(value, fractionDigits, locale)
    }

    private fun formatDecimal(value: BigDecimal, fractionDigits: Int, locale: Locale): String {
        val scale = if (value.stripTrailingZeros().scale() > 0) fractionDigits else 0
        val formatter = formatters.get()?.takeIf { it.locale == locale }
            ?: Formatter(locale).also(formatters::set)
        val number = formatter.number
        if (number.maximumFractionDigits != scale || number.minimumFractionDigits != scale) {
            number.maximumFractionDigits = scale
            number.minimumFractionDigits = scale
        }
        val formatted = number.format(value)
        // java.text.DecimalFormat on the JVM lacks a secondary grouping size.
        if (locale.language != "hi" || locale.country !in listOf("", "IN")) return formatted
        val first = formatted.indexOfFirst(Char::isDigit)
        val end = formatted.indexOfLast(Char::isWhitespace)
        if (end <= first + 2) return formatted
        val prefix = formatted.substring(first, end).filter(Char::isDigit)
        val grouped = prefix.reversed().chunked(2).joinToString(" ").reversed()
        return formatted.take(first) + grouped + formatted.substring(end)
    }
}
