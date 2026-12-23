package com.breckneck.debtbook.debt

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.debt.statement.formatPersonDebtStatement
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
        val english = "You owe me 70 RUB" to "I owe you 70 RUB"
        val traditional = "你還欠我 70 RUB" to "我還欠你 70 RUB"
        val expected = mutableMapOf(
            "es-MX" to ("Me debes 70 RUB" to "Te debo 70 RUB"),
            "es-ES" to ("Me debes 70 RUB" to "Te debo 70 RUB"),
            "pl-PL" to ("Twój dług wobec mnie: 70 RUB" to "Mój dług wobec Ciebie: 70 RUB"),
            "pt-BR" to ("Você me deve 70 RUB" to "Devo 70 RUB a você"),
            "pt-PT" to ("Deve-me 70 RUB" to "Devo-lhe 70 RUB"),
            "tr-TR" to ("Bana 70 RUB borcun var" to "Sana 70 RUB borcum var"),
            "kk-KZ" to ("Маған 70 RUB қайтаруыңыз керек" to "Сізге 70 RUB қайтаруым керек"),
            "uk-UA" to ("Ви винні мені 70 RUB" to "Маю повернути вам 70 RUB"),
            "it-IT" to ("Mi devi 70 RUB" to "Ti devo 70 RUB"),
            "id-ID" to ("Anda berutang 70 RUB kepada saya" to "Saya berutang 70 RUB kepada Anda"),
            "hi-IN" to ("आपको मुझे 70 RUB लौटाने हैं" to "मुझे आपको 70 RUB लौटाने हैं"),
            "vi-VN" to ("Bạn còn nợ tôi 70 RUB" to "Tôi còn nợ bạn 70 RUB"),
            "ja-JP" to ("あなたが私に返す金額：70 RUB" to "私があなたに返す金額：70 RUB"),
            "ko-KR" to ("제가 받을 금액: 70 RUB" to "제가 갚을 금액: 70 RUB"),
            "nl-NL" to ("Je bent me 70 RUB verschuldigd" to "Ik ben je 70 RUB verschuldigd"),
            "sv-SE" to ("Du är skyldig mig 70 RUB" to "Jag är skyldig dig 70 RUB"),
            "nb-NO" to ("Du skylder meg 70 RUB" to "Jeg skylder deg 70 RUB"),
            "no-NO" to ("Du skylder meg 70 RUB" to "Jeg skylder deg 70 RUB"),
            "da-DK" to ("Du skylder mig 70 RUB" to "Jeg skylder dig 70 RUB"),
            "fi-FI" to ("Olet minulle velkaa 70 RUB" to "Olen sinulle velkaa 70 RUB"),
            "cs-CZ" to ("Dlužíte mi 70 RUB" to "Dlužím vám 70 RUB"),
            "ar-EG" to ("تبقّى لي عندك 70 RUB" to "تبقّى لك عندي 70 RUB"),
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
                    .map { if (it.isDigit()) it.digitToInt().digitToChar() else it }.joinToString("")
                val label = if (sign > 0) labels.first else labels.second
                assertTrue("$language: $text", label in text.lines())
                assertTrue("$language: $text", "100 RUB" in text && "30 RUB" in text)
                assertEquals("$language: $text", 2, text.lines().count { "70 RUB" in it })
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
            val balance = if (lang == "ru") "Баланс — 0 RUB" else "Balance — 0 RUB"
            assertTrue(known.contains(balance) && neutral.contains(balance))
            assertTrue(known.contains(lend + "1 000 RUB") && known.contains(borrow + "1 000 RUB"))
            assertFalse(neutral.contains(lend) || neutral.contains(borrow))
            listOf("Original note", "Other note", "raw date", "+1 000 RUB", "-1 000 RUB").forEach { assertTrue(neutral.contains(it)) }
        }
    }

    @Test fun earlyOnlyStatementShowsHowIncludedMovementsChangeBalance() {
        val mixed = old.copy(sum = (-200).toBigDecimal(), info = "Early mixed note")
        // The stored balance includes an opening adjustment of +10 RUB.
        val omitted = statement(listOf(mixed), "en", "10")
        val included = statement(listOf(mixed), "en", "10", includeEarlyEntries = true)
        assertTrue(omitted.contains("You owe me 10 RUB"))
        assertTrue(included.contains("I owe you 190 RUB"))
        for (text in listOf(omitted, included)) assertTrue(text.contains("Opening balance adjustment · +10 RUB"))
        assertFalse(omitted.contains("Early mixed note"))
        assertTrue(included.contains("Entry · -200 RUB\nEarly mixed note"))
    }

    @Test fun statementListsPaymentsAndTheirTotalsUnderEachLoan() {
        val loan = old.copy(sum = 16000.toBigDecimal())
        val first = old.copy(id = 2, sum = (-3600).toBigDecimal(), date = "2025-01-02", repaymentOfId = loan.id)
        val second = first.copy(id = 3, sum = (-2400).toBigDecimal(), date = "2025-01-03")
        val rows = listOf(loan, first, second)
        assertEquals("""
            История расчётов
            Anna
            Ваш долг — 10 000 RUB

            Операции:
            ${LedgerDate.display(loan.date, Locale.forLanguageTag("ru"))} · Я одолжил вам 16 000 RUB
            Original note
            ${LedgerDate.display(first.date, Locale.forLanguageTag("ru"))} · Возврат — 3 600 RUB
            ${LedgerDate.display(second.date, Locale.forLanguageTag("ru"))} · Возврат — 2 400 RUB
            Возвращено — 6 000 RUB
            Остаток — 10 000 RUB
        """.trimIndent(), statement(rows, "ru"))
    }

    @Test fun identicalLoansKeepCommentsWithTheirOwnPaymentsAndBalances() {
        val equipment = old.copy(sum = 155.toBigDecimal(), info = "Equipment", recordedAsLoan = true)
        val rent = equipment.copy(id = 2, info = "StudioRent")
        val payment = old.copy(id = 3, sum = "-51.75".toBigDecimal(), repaymentOfId = equipment.id)
        val text = statement(listOf(equipment, rent, payment), "en")
        assertTrue(text, "You owe me 258.25 RUB" in text)
        val loans = text.split("\n\n").filter { "I lent you 155 RUB" in it }
        assertEquals(2, loans.size)
        val paid = loans.single { "Equipment" in it }
        assertTrue(paid, "Repayment — 51.75 RUB" in paid && "Remaining — 103.25 RUB" in paid)
        val unpaid = loans.single { "StudioRent" in it }
        assertTrue(unpaid, "Repayment" !in unpaid && "Remaining — 155 RUB" in unpaid)
    }

    @Test fun oldFractionsSurviveCancellationAndOpeningAdjustment() {
        val loan = old.copy(sum = "-10.005".toBigDecimal())
        val payment = old.copy(id = 2, sum = "2.50".toBigDecimal(), repaymentOfId = loan.id)
        val rows = listOf(loan, payment, payment.copy(id = 3, cancelled = true))
        // Includes a +1 opening adjustment.
        val text = statement(rows, "en", "1")
        listOf("I owe you 6.505 RUB", "Opening balance adjustment · +1 RUB", "You lent me 10.005 RUB",
            "Repayment — 2.50 RUB",
            "Repaid — 2.50 RUB", "Remaining — 7.505 RUB").forEach { assertTrue(text, text.contains(it)) }
        assertEquals(1, text.lines().count { it.endsWith("Repayment — 2.50 RUB") })
        assertFalse(text.contains("Canceled repayment"))
    }
}
