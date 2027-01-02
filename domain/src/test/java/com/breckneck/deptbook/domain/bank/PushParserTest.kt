package com.breckneck.deptbook.domain.bank

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class PushParserTest {
    private val posted = "2027-01-02"
    private val account = BankAccount("1", "test", "personal", "RUB", "8600")
    private val live = "Карта ••8600 Списано 360 ₽. Кафе. Остаток 92 640 ₽. 2027-01-02"
    private fun parse(text: String, currency: String = "RUB") = checkNotNull(PushParser.parse(listOf(text), currency))

    @Test fun contextNotSizeOrPosition() {
        for (text in listOf(
            "Остаток 92 640 ₽. Покупка 360 ₽. Карта ••8600. Бонус 5 ₽",
            "Покупка 360 ₽ · Кафе · Доступно 42 300 ₽", live,
        )) {
            val example = parse(text)
            val proposal = example.propose(account, posted, emptyList(), true)!!
            assertEquals("360", proposal.row.amount.toPlainString())
            assertFalse(proposal.row.income)
            assertNull(proposal.automaticCategory)
            assertFalse(example.structure.contains("360"))
            assertFalse(example.structure.contains("8600"))
            assertFalse(example.structure.contains("кафе"))
        }
        assertEquals(parse(live), PushParser.parse(listOf(live.take(22), live, live), "RUB"))
    }

    @Test fun languageIsNotDeviceLocale() {
        val kazakh = parse("Остаток 48 000 ₸. Зачисление зарплаты 25 000 ₸", "KZT")
        assertEquals(true, kazakh.income)
        assertEquals("25000", kazakh.suggested!!.amount.toPlainString())
        val english = parse("Card ••1234 charged USD 12.50 at SHOP. Available USD 725.10", "USD")
        assertEquals("12.5", english.suggested!!.amount.toPlainString())
        assertEquals("1234", english.card)
        val portuguese = parse("Compra de R$ 1.234,56 aprovada. Saldo R$ 3.000,00", "BRL")
        assertEquals("1234.56", portuguese.suggested!!.amount.toPlainString())
        assertEquals("hold", portuguese.kind)
        val arabic = parse("Payment ١٢٣٫٤٥ USD", "USD")
        assertEquals("123.45", arabic.suggested!!.amount.toPlainString())
        assertEquals("KWD", parse("Charged KWD 12.345", "KWD").suggested!!.currency)
        assertNull(PushParser.parse(listOf("Charged $12.50"), "RUB"))
    }

    @Test fun denyBeforeLearning() {
        for (text in listOf("Код для покупки", "OTP", "Подтвердите перевод", "Ваш PIN", "Скидка до 360 ₽",
            "Вход выполнен", "Одобрен кредит", "Платёж отклонён", "Не списано 360 ₽", "Покупка не прошла",
            "Payment declined", "Compra não aprovada", "passcode", "verification code")) {
            assertNull(PushParser.parse(listOf(text, live), "RUB"), text)
        }
        assertNull(PushParser.parse(listOf("X".repeat(4096), live), "RUB"))
        assertNull(PushParser.parse(listOf("Поступление 400"), "RUB"))
        assertNull(PushParser.parse(listOf("Операция по карте"), "RUB"))
        assertNull(parse("Перевод 5 000 ₽").income)
        assertNull(parse("Покупка 100 ₽ и 300 ₽").suggested)
        assertFalse(parse("Списано 100 ₽, комиссия 3 ₽. USD 1.20. Остаток 300 ₽").final)
        assertNull(parse("Списано +100 ₽").income)
    }

    @Test fun optInRequiresDistinctLiveEvidenceAndMatchingAccount() {
        val example = parse(live)
        val rule = PushRule(example.structure, "списано", false, 42)
        val first = rule.confirm("a", "x", 10)
        assertFalse(first.ready)
        assertFalse(first.confirm("b", "x", 20).ready)
        assertFalse(first.confirm("a", "y", 20).ready)
        val second = first.confirm("b", "y", 20)
        assertTrue(second.ready)
        assertNull(example.propose(account, posted, listOf(second), true)!!.automaticCategory)
        val enabled = second.copy(automatic = true)
        fun category(text: String, sender: Boolean = true, target: BankAccount = account) =
            parse(text).propose(target, posted, listOf(enabled), sender)?.automaticCategory
        assertEquals(42, category(live.replace("360", "550")))
        assertNull(category(live, false))
        assertNull(category(live, target = account.copy(mask = "8888")))
        assertNull(category(live, target = account.copy(hidden = true)))
        assertNull(category(live.replace("2027-01-02", "")))
        assertNull(category(live.replace("2027-01-02", "2026-12-01")))
        assertNull(category(live.replace("Списано", "Зачислено")))
        assertNull(category(live.replace("Списано", "Остаток").replace("Остаток 92", "Списано 92")))
        assertNull(category(live.replace("360 ₽", "360 €")))
        assertNull(category(live + " Бонус 3 ₽"))
        assertNull(category(live + " ..."))
        assertNull(example.propose(account, posted, listOf(enabled, enabled), true)!!.automaticCategory)
    }

    @Test fun learnedAnchorMayResolveUnknownDraftButNeverAuthorizesIt() {
        val example = parse("Операция 450 ₽. Сумма 380 ₽. Остаток 700 ₽")
        assertNull(example.propose(account, posted, emptyList(), false))
        val rule = PushRule(example.structure, "сумма", true, 9)
        val proposal = example.propose(account, posted, listOf(rule), false)!!
        assertEquals("380", proposal.row.amount.toPlainString())
        assertTrue(proposal.row.income)
        assertNull(proposal.automaticCategory)
    }
}
