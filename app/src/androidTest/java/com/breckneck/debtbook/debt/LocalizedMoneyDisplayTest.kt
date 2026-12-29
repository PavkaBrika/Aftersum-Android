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

    @Test fun rublesKeepTheAmountSeparateFromTheCurrencyOnAndroid() {
        // Android 11 rejects FieldPosition(NumberFormat.Field.CURRENCY) for BigDecimal.
        val locale = Locale.forLanguageTag("ru-RU")
        val amount = "123.45".toBigDecimal()
        assertEquals("123,45", MoneyDisplay.format(amount, "RUB", locale))
        val label = MoneyDisplay.symbolLabel(amount, "RUB", locale, signed = true, exact = true)
        assertEquals("+123,45", label.text.take(label.suffixStart))
        assertEquals("\u00a0₽", label.text.drop(label.suffixStart))
        assertEquals("123,45\u00a0RUB", MoneyDisplay.withCode(amount, "RUB", locale))
    }

    @Test fun arabicDigitGroupsStayInVisualOrderInCardsAndStatements() {
        val locale = Locale.forLanguageTag("ar-EG-u-nu-arab")
        val ar = resources(locale)
        val amount = "123456789.12".toBigDecimal()
        val paint = TextPaint().apply { textSize = 24f }
        val lines = listOf(
            MoneyDisplay.withSymbol(amount, "USD", locale),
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

    @Test fun regionalMoneyAcrossStoreMarkets() {
        val markets = "ru-RU/RUB en-US/USD de-DE/EUR fr-FR/EUR es-ES/EUR es-MX/MXN pt-BR/BRL pt-PT/EUR tr-TR/TRY kk-KZ/KZT uk-UA/UAH pl-PL/PLN it-IT/EUR id-ID/IDR hi-IN/INR vi-VN/VND ja-JP/JPY ko-KR/KRW nl-NL/EUR sv-SE/SEK nb-NO/NOK da-DK/DKK fi-FI/EUR cs-CZ/CZK ar-AE-u-nu-arab/AED zh-Hant-TW/TWD"
        for (market in markets.split(' ')) {
            val (tag, code) = market.split('/')
            val locale = Locale.forLanguageTag(tag)
            val amount = "1234567.5".toBigDecimal()
            val text = MoneyDisplay.withSymbol(amount, code, locale, signed = true)
            val exact = MoneyDisplay.withCode(amount, code, locale)
            android.util.Log.i("RegionalMoney", "$market $text | $exact")
            assertTrue("$market $exact", code in exact)
            assertEquals(1, text.count { it == '+' })
            assertEquals(if (code == "JPY") 7 else 9, text.count(Char::isDigit))
            assertTrue(text, text.none { it == ' ' })
        }
        assertEquals("+$1,216", MoneyDisplay.withSymbol(1216.toBigDecimal(), "USD", Locale.US, signed = true))
        assertEquals("-$18", MoneyDisplay.withSymbol((-18).toBigDecimal(), "USD", Locale.US, signed = true))
        assertEquals("1.216,52\u00a0€", MoneyDisplay.withSymbol("1216.52".toBigDecimal(), "EUR", Locale.GERMANY))
        assertTrue("OLD" in MoneyDisplay.withSymbol(10.toBigDecimal(), "OLD", Locale.US))
        assertTrue(MoneyDisplay.withSymbol("0.00001".toBigDecimal(), "USD", Locale.US, exact = true).endsWith("0.00001"))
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
