package com.breckneck.debtbook.finance.main

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import java.math.BigDecimal
import java.math.MathContext
import java.text.NumberFormat
import java.util.Locale

private const val MaxInlineMarkers = 5
private val SmallFraction = BigDecimal("0.05")
private val MinFraction = BigDecimal("0.0001")

// The first and last sectors are neighbours, too. Keep the saved colours outside this chart.
internal fun List<CategorySector>.distinguishNeighbours(): List<CategorySector> {
    if (size < 2) return this
    val result = mutableListOf<CategorySector>()
    forEachIndexed { index, sector ->
        val previous = result.lastOrNull()?.color
        val next = if (index == lastIndex) result.first().color else null
        val color = sector.color
        val darker = color.luminance() > .35f
        val alternate = lerp(color, if (darker) Color.Black else Color.White, .18f)
        result += when {
            color != previous && color != next -> sector
            alternate != previous && alternate != next -> sector.copy(color = alternate)
            else -> sector.copy(color = lerp(color, if (darker) Color.Black else Color.White, .36f))
        }
    }
    return result
}

internal data class RingSlice(
    val row: CategoryTotal?, // null denotes the combined share of the small categories
    val color: Color,
    val start: Float,
    val sweep: Float,
) {
    val middle get() = start + sweep / 2
    val fine get() = sweep < 18f // 5% of the currently displayed ring
}

internal data class AnalyticsRingLayout(
    val slices: List<RingSlice>,
    val small: List<CategoryTotal>,
    val smallTotal: BigDecimal,
    val expanded: Boolean,
    val rotation: Float,
) {
    val grouped get() = small.size > MaxInlineMarkers
}

internal fun FinanceTotals.ringLayout(expanded: Boolean, groupColor: Color): AnalyticsRingLayout {
    val sectors = categorySectors().distinguishNeighbours()
    val threshold = total * SmallFraction
    val small = sectors.map { it.row }.filter { it.amount < threshold }
    val sum = small.sumOf { it.amount }
    val grouped = small.size > MaxInlineMarkers
    val slices = when {
        grouped && expanded -> FinanceTotals(small, sum).categorySectors().distinguishNeighbours()
        grouped -> sectors.filter { it.row.amount >= threshold }
        else -> sectors
    }.map { RingSlice(it.row, it.color, it.start, it.sweep) }.toMutableList()
    val sweep = if (small.isEmpty()) 0f else sum.divide(total, MathContext.DECIMAL64).toFloat() * 360f
    if (grouped && !expanded) {
        slices += RingSlice(null, groupColor, 360f - sweep, sweep)
    }
    // Centre the small sector(s) at twelve o’clock, including the inline marker layout.
    val detail = grouped && expanded
    return AnalyticsRingLayout(slices, small, sum, detail, if (detail) 0f else sweep / 2)
}

// The denominator is always the full period, even inside the expanded ring.
internal fun NumberFormat.chartShare(amount: BigDecimal, total: BigDecimal): String {
    val fraction = amount.divide(total, MathContext.DECIMAL128)
    return if (amount.signum() > 0 && fraction < MinFraction) "<" + format(MinFraction)
    else format(fraction)
}

// The existing category row supplies its own localized percent sign.
internal fun CategoryTotal.smallShareLabel(total: BigDecimal, locale: Locale): String? {
    if (amount.signum() <= 0 || amount >= total * SmallFraction) return null
    val format = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }
    val fraction = amount.divide(total, MathContext.DECIMAL128)
    return if (fraction < MinFraction) "<" + format.format(MinFraction.movePointRight(2))
    else format.format(fraction.movePointRight(2))
}
