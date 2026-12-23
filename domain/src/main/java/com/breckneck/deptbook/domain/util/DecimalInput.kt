package com.breckneck.deptbook.domain.util

import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.util.Locale

object DecimalInput {
    // Only user-entered amounts are normalized. MoneyPolicy keeps its strict storage/CSV syntax.
    fun normalize(text: String): String {
        if (text.none { it in '०'..'९' }) return text
        return buildString(text.length) {
            for (c in text) append(if (c in '०'..'९') c.digitToInt().digitToChar() else c)
        }
    }

    fun parse(text: String, currency: String? = "USD", previous: BigDecimal? = null): BigDecimal? {
        val normalized = normalize(text)
        // Editing a note must not force rounding a legacy amount with extra precision.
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
