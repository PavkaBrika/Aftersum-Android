package com.breckneck.debtbook.debt

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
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
