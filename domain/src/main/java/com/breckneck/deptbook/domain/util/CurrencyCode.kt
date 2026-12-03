package com.breckneck.deptbook.domain.util

private val isoCode = Regex("[A-Z]{3}")
private val regionalIndicators = 0x1F1E6..0x1F1FF

/** Recognizes currency picker labels that made it into saved data. */
fun normalizeCurrencyCode(value: String): String {
    val trimmed = value.trim()
    val code = trimmed.takeLast(3)
    if (!isoCode.matches(code)) return value

    val prefix = trimmed.dropLast(3).trimEnd()
    val flag = prefix.length == 4 &&
        prefix.codePointAt(0) in regionalIndicators && prefix.codePointAt(2) in regionalIndicators
    return if (prefix.isEmpty() || flag || prefix == "🌐") code else value
}
