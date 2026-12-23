package com.breckneck.deptbook.domain.util

import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.util.Locale

object DecimalInput {
    // Normalize digits only. Removing a separator while typing can change the meaning of the next key.
    fun normalize(text: String): String = buildString(text.length) {
        for (c in text) append(when {
            c.isDigit() -> c.digitToInt().digitToChar()
            c == '٫' -> '.'
            c == '−' -> '-'
            else -> c
        })
    }

    private val decimal = Regex("[+-]?[0-9]{1,18}(?:[.,]([0-9]+))?")
    private val spaces = setOf(' ', '\u00a0', '\u202f')

    // Returns a decimal string only when the complete integer part has the expected group sizes.
    private fun grouped(value: String, locale: Locale): String? {
        if (value.all { it.isDigit() || it == '-' || it == '+' }) return null
        val symbols = DecimalFormatSymbols(locale)
        val separator = value.firstOrNull { it in spaces || it == '٬' || it == symbols.groupingSeparator }
            ?: return null
        val group = if (separator in spaces) ' ' else separator
        val text = if (separator in spaces) value.replace('\u00a0', ' ').replace('\u202f', ' ') else value
        val point = when (group) {
            ' ' -> text.firstOrNull { it == '.' || it == ',' } ?: '.'
            '٬' -> '.'
            else -> symbols.decimalSeparator
        }
        val integer = text.substringBefore(point)
        val parts = integer.removePrefix("-").removePrefix("+").split(group)
        val size = if (locale.usesIndianGrouping()) 2 else 3
        if (parts.size < 2 || parts.first().length !in 1..size || parts.last().length != 3) return null
        if (parts.any { part -> part.any { !it.isDigit() } }) return null
        if ((1 until parts.lastIndex).any { parts[it].length != size }) return null
        val plain = integer.replace(group.toString(), "") + text.drop(integer.length)
        return plain.takeIf(decimal::matches)
    }

    private fun plain(text: String, currency: String?): BigDecimal? {
        val match = decimal.matchEntire(text) ?: return null
        val scale = currency?.let(MoneyPolicy::scale) ?: 4
        if (match.groupValues[1].length > scale) return null
        return MoneyPolicy.parse(text, currency)
    }

    data class Result(val amount: BigDecimal?, val ambiguous: Boolean = false, val excessPrecision: Boolean = false)

    fun resolve(
        text: String, currency: String?, previous: BigDecimal? = null, locale: Locale = Locale.getDefault(),
        alternate: BigDecimal? = null,
    ): Result {
        val value = normalize(text.trim())
        val ungrouped = grouped(value, locale)
        // An untouched legacy fraction can become a valid group after the system region changes.
        // Never turn 1.234 into 1234, or ignore a deliberate paste by silently restoring the old value.
        if (previous != null || alternate != null) {
            val canonical = value.replace(',', '.')
            val matching = when (canonical) {
                previous?.stripTrailingZeros()?.toPlainString() -> previous
                alternate?.stripTrailingZeros()?.toPlainString() -> alternate
                else -> null
            }
            if (matching != null) {
                if (ungrouped != null && plain(ungrouped, currency) != null) return Result(null, ambiguous = true)
                return Result(matching)
            }
        }
        val fraction = plain(value, currency)
        val grouped = ungrouped?.let { plain(it, currency) }
        if (fraction != null && grouped != null && fraction.compareTo(grouped) != 0) return Result(null, ambiguous = true)
        val amount = fraction ?: grouped
        val digits = decimal.matchEntire(ungrouped ?: value)?.groupValues?.get(1)
        return Result(amount, excessPrecision = amount == null && currency != null &&
            digits != null && digits.length > MoneyPolicy.scale(currency))
    }

    fun parse(
        text: String, currency: String? = "USD", previous: BigDecimal? = null, locale: Locale = Locale.getDefault(),
    ): BigDecimal? = resolve(text, currency, previous, locale).amount

    fun exceedsPrecision(text: String, currency: String, locale: Locale = Locale.getDefault()): Boolean =
        resolve(text, currency, locale = locale).excessPrecision

    fun format(value: BigDecimal, locale: Locale = Locale.getDefault(), currency: String? = null): String {
        val exact = value.stripTrailingZeros()
        val padded = if (exact.scale() > 0 && currency != null) {
            exact.setScale(maxOf(exact.scale(), MoneyPolicy.scale(currency)))
        } else exact
        return padded.toPlainString().replace('.', DecimalFormatSymbols(locale).decimalSeparator)
    }
}
