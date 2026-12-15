package com.breckneck.debtbook.finance

import android.graphics.Paint
import com.breckneck.debtbook.finance.create_category.model.emojiGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryGlyphTest {
    @Test fun eachIconHasADistinctVisibleGlyph() {
        val paint = Paint()
        val images = emojiGroups.flatMap { it.emojis }
        val glyphs = images.map { image ->
            val original = String(Character.toChars(image))
            val glyph = categoryGlyph(image)
            assertTrue("Missing glyph for $original", paint.hasGlyph(glyph))
            if (paint.hasGlyph(original)) assertEquals(original, glyph)
            glyph
        }
        assertEquals(images.size, glyphs.distinct().size)
    }
}
