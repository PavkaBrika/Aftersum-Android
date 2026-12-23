package com.breckneck.debtbook.debt

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.MoneyRegion
import com.breckneck.debtbook.debt.statement.formatPersonDebtStatement
import com.breckneck.debtbook.debt.statement.statementMoney
import com.breckneck.deptbook.domain.model.CardJournal
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.HumanDomain
import com.breckneck.deptbook.domain.util.DebtOrderAttribute
import com.breckneck.deptbook.domain.util.LedgerDate
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class PersonDebtStatementTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val old = DebtDomain(1, 1000.toBigDecimal(), 1, "Original note", "2025-01-01")
    private fun rub(value: String, signed: Boolean = false) =
        value.toBigDecimal().statementMoney("RUB", MoneyRegion.locale, signed)

    private fun statement(
        rows: List<DebtDomain>,
        language: String,
        openingAdjustment: String = "0",
        includeEarlyEntries: Boolean = false
    ): String {
        val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
        val adjustment = openingAdjustment.toBigDecimal()
        val person = HumanDomain(1, "Anna", adjustment + rows.sumOf { it.effectiveSum }, "RUB", adjustment)
        val statement = CardJournal(person, rows, emptyList())
            .statement(false, includeEarlyEntries, DebtOrderAttribute.CreationDate to false)
        return formatPersonDebtStatement(context.createConfigurationContext(config).resources,
            person.name, person.currency, statement, Locale.forLanguageTag(language))
    }

    @Test fun bothLoanDirectionsAfterPartialRepayment() {
        val remaining = rub("70")
        val english = "You owe me $remaining" to "I owe you $remaining"
        val traditional = "你還欠我 $remaining" to "我還欠你 $remaining"
        val expected = mutableMapOf(
            "es-MX" to ("Me debes $remaining" to "Te debo $remaining"),
            "es-ES" to ("Me debes $remaining" to "Te debo $remaining"),
            "pl-PL" to ("Twój dług wobec mnie: $remaining" to "Mój dług wobec Ciebie: $remaining"),
            "pt-BR" to ("Você me deve $remaining" to "Devo $remaining a você"),
            "pt-PT" to ("Deve-me $remaining" to "Devo-lhe $remaining"),
            "tr-TR" to ("Bana $remaining borcun var" to "Sana $remaining borcum var"),
            "kk-KZ" to ("Маған $remaining қайтаруыңыз керек" to "Сізге $remaining қайтаруым керек"),
            "uk-UA" to ("Ви винні мені $remaining" to "Маю повернути вам $remaining"),
            "it-IT" to ("Mi devi $remaining" to "Ti devo $remaining"),
            "id-ID" to ("Anda berutang $remaining kepada saya" to "Saya berutang $remaining kepada Anda"),
            "hi-IN" to ("आपको मुझे $remaining लौटाने हैं" to "मुझे आपको $remaining लौटाने हैं"),
            "vi-VN" to ("Bạn còn nợ tôi $remaining" to "Tôi còn nợ bạn $remaining"),
            "ja-JP" to ("あなたが私に返す金額：$remaining" to "私があなたに返す金額：$remaining"),
            "ko-KR" to ("제가 받을 금액: $remaining" to "제가 갚을 금액: $remaining"),
            "nl-NL" to ("Je bent me $remaining verschuldigd" to "Ik ben je $remaining verschuldigd"),
            "sv-SE" to ("Du är skyldig mig $remaining" to "Jag är skyldig dig $remaining"),
            "nb-NO" to ("Du skylder meg $remaining" to "Jeg skylder deg $remaining"),
            "no-NO" to ("Du skylder meg $remaining" to "Jeg skylder deg $remaining"),
            "da-DK" to ("Du skylder mig $remaining" to "Jeg skylder dig $remaining"),
            "fi-FI" to ("Olet minulle velkaa $remaining" to "Olen sinulle velkaa $remaining"),
            "cs-CZ" to ("Dlužíte mi $remaining" to "Dlužím vám $remaining"),
            "ar-EG" to ("تبقّى لي عندك $remaining" to "تبقّى لك عندي $remaining"),
            "zh-TW" to traditional,
            "zh-Hant" to traditional,
            "zh-Hant-TW" to traditional,
            "zh-CN" to english,
            "zh-Hans-CN" to english,
            "zh-SG" to english,
            "ro-RO" to english,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            expected["zh-Hant-CN"] = traditional
            expected["zh-Hant-SG"] = traditional
        }
        for ((language, labels) in expected) {
            for (sign in listOf(1, -1)) {
                val loan = old.copy(sum = (sign * 100).toBigDecimal(), recordedAsLoan = true)
                val payment = old.copy(id = 2, sum = (-sign * 30).toBigDecimal(), repaymentOfId = loan.id)
                val raw = statement(listOf(loan, payment), language)
                if (language == "ar-EG") assertTrue(raw, "\u2068Anna\u2069" in raw)
                val text = raw.filterNot { it in '\u2066'..'\u2069' }
                val label = if (sign > 0) labels.first else labels.second
                assertTrue("$language: $text", label in text.lines())
                assertTrue("$language: $text", rub("100") in text && rub("30") in text)
                assertEquals("$language: $text", 2, text.lines().count { remaining in it })
            }
        }
    }

    @Test fun daysAndOperationsUseSlavicPluralForms() {
        val counts = listOf(1, 2, 5, 12, 22)
        fun checkForms(tag: String, id: Int, expected: List<String>) {
            val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
            val res = context.createConfigurationContext(config).resources
            assertEquals(tag, expected, counts.map { res.getQuantityString(id, it, it).substringAfterLast(' ') })
        }
        checkForms("pl-PL", R.plurals.overview_soon, listOf("dzień", "dni", "dni", "dni", "dni"))
        checkForms("pl-PL", R.plurals.operation_matches, listOf("operację.", "operacje.", "operacji.", "operacji.", "operacje."))
        checkForms("uk-UA", R.plurals.overview_soon, listOf("день", "дні", "днів", "днів", "дні"))
        checkForms("uk-UA", R.plurals.operation_matches, listOf("операцію.", "операції.", "операцій.", "операцій.", "операції."))
    }

    @Test fun oppositeLoansAndUnclassifiedMovementsInRussianAndEnglish() {
        val oldRows = listOf(old, old.copy(id = 2, sum = -old.sum, info = "Other note", date = "raw date"))
        for (lang in listOf("ru", "en")) {
            val neutral = statement(oldRows, lang, includeEarlyEntries = true)
            val known = statement(oldRows.map { it.copy(recordedAsLoan = true) }, lang)
            val lend = if (lang == "ru") "Я одолжил вам " else "I lent you "
            val borrow = if (lang == "ru") "Вы одолжили мне " else "You lent me "
            val balance = if (lang == "ru") "Баланс — ${rub("0")}" else "Balance — ${rub("0")}"
            assertTrue(known.contains(balance) && neutral.contains(balance))
            assertTrue(known.contains(lend + rub("1000")) && known.contains(borrow + rub("1000")))
            assertFalse(neutral.contains(lend) || neutral.contains(borrow))
            listOf("Original note", "Other note", "raw date", rub("1000", signed = true), "${rub("-1000")}").forEach { assertTrue(neutral.contains(it)) }
        }
    }

    @Test fun earlyOnlyStatementShowsHowIncludedMovementsChangeBalance() {
        val mixed = old.copy(sum = (-200).toBigDecimal(), info = "Early mixed note")
        // The stored balance includes an opening adjustment of +10 RUB.
        val omitted = statement(listOf(mixed), "en", "10")
        val included = statement(listOf(mixed), "en", "10", includeEarlyEntries = true)
        assertTrue(omitted.contains("You owe me ${rub("10")}"))
        assertTrue(included.contains("I owe you ${rub("190")}"))
        for (text in listOf(omitted, included)) assertTrue(text.contains("Opening balance adjustment · ${rub("10", signed = true)}"))
        assertFalse(omitted.contains("Early mixed note"))
        assertTrue(included.contains("Entry · ${rub("-200")}\nEarly mixed note"))
    }

    @Test fun statementListsPaymentsAndTheirTotalsUnderEachLoan() {
        val loan = old.copy(sum = 16000.toBigDecimal())
        val first = old.copy(id = 2, sum = (-3600).toBigDecimal(), date = "2025-01-02", repaymentOfId = loan.id)
        val second = first.copy(id = 3, sum = (-2400).toBigDecimal(), date = "2025-01-03")
        val rows = listOf(loan, first, second)
        assertEquals("""
            История расчётов
            Anna
            Ваш долг — ${rub("10000")}

            Операции:
            ${LedgerDate.display(loan.date, Locale.forLanguageTag("ru"))} · Я одолжил вам ${rub("16000")}
            Original note
            ${LedgerDate.display(first.date, Locale.forLanguageTag("ru"))} · Возврат — ${rub("3600")}
            ${LedgerDate.display(second.date, Locale.forLanguageTag("ru"))} · Возврат — ${rub("2400")}
            Возвращено — ${rub("6000")}
            Остаток — ${rub("10000")}
        """.trimIndent(), statement(rows, "ru"))
    }

    @Test fun identicalLoansKeepCommentsWithTheirOwnPaymentsAndBalances() {
        val equipment = old.copy(sum = 155.toBigDecimal(), info = "Equipment", recordedAsLoan = true)
        val rent = equipment.copy(id = 2, info = "StudioRent")
        val payment = old.copy(id = 3, sum = "-51.75".toBigDecimal(), repaymentOfId = equipment.id)
        val text = statement(listOf(equipment, rent, payment), "en")
        assertTrue(text, "You owe me ${rub("258.25")}" in text)
        val loans = text.split("\n\n").filter { "I lent you ${rub("155")}" in it }
        assertEquals(2, loans.size)
        val paid = loans.single { "Equipment" in it }
        assertTrue(paid, "Repayment — ${rub("51.75")}" in paid && "Remaining — ${rub("103.25")}" in paid)
        val unpaid = loans.single { "StudioRent" in it }
        assertTrue(unpaid, "Repayment" !in unpaid && "Remaining — ${rub("155")}" in unpaid)
    }

    @Test fun oldFractionsSurviveCancellationAndOpeningAdjustment() {
        val loan = old.copy(sum = "-10.005".toBigDecimal())
        val payment = old.copy(id = 2, sum = "2.50".toBigDecimal(), repaymentOfId = loan.id)
        val rows = listOf(loan, payment, payment.copy(id = 3, cancelled = true))
        // Includes a +1 opening adjustment.
        val text = statement(rows, "en", "1")
        listOf("I owe you ${rub("6.505")}", "Opening balance adjustment · ${rub("1", signed = true)}", "You lent me ${rub("10.005")}",
            "Repayment — ${rub("2.50")}",
            "Repaid — ${rub("2.50")}", "Remaining — ${rub("7.505")}").forEach { assertTrue(text, text.contains(it)) }
        assertEquals(1, text.lines().count { it.endsWith("Repayment — ${rub("2.50")}") })
        assertFalse(text.contains("Canceled repayment"))
    }
}
