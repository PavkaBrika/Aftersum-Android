package com.breckneck.deptbook.domain.util

import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.util.Locale

object DecimalInput {
    // Normalize only editable amounts. CSV, backup and database formats stay locale independent.
    private val arabicGroups = Regex("[+-]?[0-9]{1,3}(?:٬[0-9]{3}){1,5}(?:[.][0-9]+)?")

    fun normalize(text: String): String {
        if (text.none { it in '०'..'९' || it in '٠'..'٩' || it in '۰'..'۹' || it == '٫' || it == '٬' }) return text
        val value = buildString(text.length) {
            for (c in text) append(when (c) {
                in '०'..'९', in '٠'..'٩', in '۰'..'۹' -> c.digitToInt().digitToChar()
                '٫' -> '.'
                else -> c
            })
        }
        return if (arabicGroups.matches(value)) value.replace("٬", "") else value
    }

    fun parse(text: String, currency: String? = "USD", previous: BigDecimal? = null): BigDecimal? {
        // Editing a note must not force rounding a legacy amount with extra precision.
        val normalized = normalize(text)
        if (previous != null && normalized.trim().replace(',', '.') == previous.stripTrailingZeros().toPlainString()) return previous
        return MoneyPolicy.parse(normalized, currency)
    }
    fun exceedsPrecision(text: String, currency: String): Boolean {
        val amount = parse(text, currency = null) ?: return false
        return amount.scale() > MoneyPolicy.scale(currency)
    }

    fun isEditable(text: String, currency: String = "USD", previous: CharSequence = ""): Boolean {
        val normalized = normalize(text)
        // After a currency change, allow backspacing through the old fractional part.
        if (normalized.length < previous.length) {
            val old = normalize(previous.toString())
            if (normalized.length < old.length && old.startsWith(normalized)) return true
        }
        return Regex("[+-]?[0-9]{0,18}(?:[.,][0-9]{0,${MoneyPolicy.scale(currency)}})?").matches(normalized)
    }

    fun format(value: BigDecimal, locale: Locale = Locale.getDefault(), currency: String? = null): String {
        val exact = value.stripTrailingZeros()
        val padded = if (exact.scale() > 0 && currency != null) {
            exact.setScale(maxOf(exact.scale(), MoneyPolicy.scale(currency)))
        } else exact
        return padded.toPlainString().replace('.', DecimalFormatSymbols(locale).decimalSeparator)
    }
}
