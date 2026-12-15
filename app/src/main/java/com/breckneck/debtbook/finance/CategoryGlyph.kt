package com.breckneck.debtbook.finance

import android.graphics.Paint

// Keep the original code point in storage and backups, even on phones with an older emoji font.
internal fun categoryGlyph(image: Int): String {
    val glyph = String(Character.toChars(image))
    return missingGlyphs[glyph] ?: glyph
}

private val missingGlyphs by lazy {
    val paint = Paint()
    mapOf(
        "🍽" to "🍴", "🛒" to "🏪", "🛍" to "🏬", "🧸" to "🐻",
        "🛋" to "💺", "🧹" to "🛁", "🕯" to "🔦", "🏛" to "🏣",
        "🧾" to "📜", "🛡" to "🔒", "🩺" to "🏥", "🦷" to "😁",
        "🏋" to "💪", "🧘" to "💆", "🖨" to "📠", "🧪" to "🔎",
        "🥂" to "🍻", "🏖" to "🌴", "🦋" to "🐞",
    ).filterKeys { !paint.hasGlyph(it) }
}
