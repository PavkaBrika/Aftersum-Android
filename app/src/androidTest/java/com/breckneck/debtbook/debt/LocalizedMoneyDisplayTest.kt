package com.breckneck.debtbook.debt

import android.content.Context
import android.content.res.Configuration
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.debt.statement.statementMoney
import com.breckneck.debtbook.debt.statement.statementPart
import com.breckneck.deptbook.domain.util.MoneyDisplay
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalizedMoneyDisplayTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun resources(locale: Locale) = context.createConfigurationContext(
        Configuration(context.resources.configuration).apply { setLocale(locale) }
    ).resources

    @Test fun arabicDigitGroupsStayInVisualOrderInCardsAndStatements() {
        val locale = Locale.forLanguageTag("ar-EG-u-nu-arab")
        val ar = resources(locale)
        val amount = "123456789.12".toBigDecimal()
        val paint = TextPaint().apply { textSize = 24f }
        val lines = listOf(
            MoneyDisplay.format(amount, "USD", locale) + "\u00a0$",
            ar.getString(R.string.statement_you_owe, amount.statementMoney("USD", locale)),
            (-amount).statementMoney("USD", locale, signed = true).statementPart(locale),
        )
        for (text in lines) {
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, 1024)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .build()
            val digits = text.indices.filter { text[it].isDigit() }
            assertEquals(text, 11, digits.size)
            // Sample inside each group to avoid ambiguous caret positions at bidi boundaries.
            val positions = listOf(1, 4, 7, 10).map { layout.getPrimaryHorizontal(digits[it]) }
            assertTrue("$text $positions", positions.zipWithNext().all { (a, b) -> a < b })
        }
    }

    @Test fun legacyBackupWarningNamesTheCurrencyAndPhoneTimeZone() {
        val timeZoneLabels = mapOf(
            "ja-JP" to "タイムゾーン（", "ko-KR" to "시간대(", "zh-TW" to "時區（",
            "nl-NL" to "tijdzone van je telefoon (", "sv-SE" to "tidszon (",
            "nb-NO" to "tidssone (", "da-DK" to "tidszone (", "fi-FI" to "aikavyöhykkeen (",
            "cs-CZ" to "časovým pásmem telefonu (", "ar-EG" to "المنطقة الزمنية للهاتف (",
        )
        for ((tag, label) in timeZoneLabels) {
            val text = resources(Locale.forLanguageTag(tag))
                .getString(R.string.backup_legacy_warning, "GMT+03:00", "JPY")
                .filterNot { it in '\u2066'..'\u2069' }
            assertTrue("$tag $text", "${label}GMT+03:00" in text)
            assertTrue("$tag $text", "JPY" in text.substringBefore(label))
        }
    }
}
