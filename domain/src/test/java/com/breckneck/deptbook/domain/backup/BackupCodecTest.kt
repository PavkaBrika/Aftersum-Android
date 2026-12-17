package com.breckneck.deptbook.domain.backup

import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class BackupCodecTest {
    private val codec = BackupCodec()
    private fun fixture() = AppDataLists(
        listOf(HumanDomain(1, "Person", "999999999999999999.99".toBigDecimal(), "EUR", "0.01".toBigDecimal())),
        listOf(DebtDomain(2, "999999999999999999.98".toBigDecimal(), 1, "Note", "2026-11-15", "15 Nov 2026", recordedAsLoan = true)),
        listOf(Finance(3, "0.01".toBigDecimal(), Date(1794700800123L), "Info", 4, "EUR", "2026-11-15")),
        listOf(FinanceCategory(4, "Food", FinanceCategoryState.EXPENSE, "#123456", 123)),
        listOf(Goal(5, "Goal", "1000".toBigDecimal().stripTrailingZeros(), "20.3".toBigDecimal(), "JPY", null, Date(1794700800123L), Date(1794787200000L), "20.1".toBigDecimal(), "2026-11-16")),
        listOf(GoalDeposit(6, "0.2".toBigDecimal(), Date(1794700800123L), 5, isInitial = true)),
    )
    private fun encoded() = codec.encode(fixture(), mapOf(5 to "aW1hZ2U="), 1794700800123L)

    @Test fun `only built in categories retain translated labels after restore`() {
        val original = fixture()
        val row = original.financeCategoryList.single().copy(name = "Shopping", preset = true)
        val root = JsonParser.parseString(codec.encode(original.copy(financeCategoryList = listOf(row)))).asJsonObject
        val restored = codec.decode(root.toString()).data.financeCategoryList.single()
        assertEquals(row, restored)
        assertEquals("Покупки", restored.expensePreset()?.label("ru"))
        root.getAsJsonObject("data").getAsJsonArray("financeCategoryList")[0].asJsonObject.remove("preset")
        assertNull(codec.decode(root.toString()).data.financeCategoryList.single().expensePreset())
    }

    @Test fun `versioned round trip is lossless for every table and metadata`() {
        val text = encoded()
        assertTrue(text.contains("\"sum\":\"999999999999999999.98\""))
        val document = codec.decode(text)
        assertEquals(fixture(), document.data)
        assertEquals(1794700800123L, document.createdAt)
        assertEquals(6, document.recordCount)
        assertEquals("aW1hZ2U=", document.photos[5])
        assertFalse(document.legacy)
    }

    @Test fun `v7 has no plans and cannot silently erase them from a v8 document`() {
        val old = JsonParser.parseString(encoded()).asJsonObject
        old.addProperty("formatVersion", 7)
        val payload = old.getAsJsonObject("data")
        listOf("expenseLimits", "loanChecks", "workOrders", "orderLinks").forEach(payload::remove)
        assertEquals(fixture(), codec.decode(old.toString()).data)
        old.addProperty("formatVersion", 8)
        assertThrows(IllegalArgumentException::class.java) { codec.decode(old.toString()) }
    }

    @Test fun `a downgraded backup cannot discard archives or split identifiers even with matching row counts`() {
        fun oldPayload(edit: (com.google.gson.JsonObject) -> Unit) {
            val root = JsonParser.parseString(encoded()).asJsonObject
            root.addProperty("formatVersion", 7)
            edit(root.getAsJsonObject("data"))
            assertThrows(IllegalArgumentException::class.java) { codec.decode(root.toString()) }
        }
        oldPayload { it.getAsJsonArray("goalList")[0].asJsonObject.addProperty("archivedDay", "2026-11-15") }
        oldPayload { it.getAsJsonArray("goalDepositList")[0].asJsonObject.addProperty("splitId", "request-123456789") }
        oldPayload { it.add("goalSplitRule", Gson().toJsonTree(GoalSplitRule(5, 7, 40))) }
        oldPayload { it.getAsJsonArray("workOrders").add(Gson().toJsonTree(WorkOrder(1, "Delivery", "EUR"))) }
    }

    @Test fun `v8 validates limits orders checks archives and split history`() {
        val book = fixture()
        val goal = book.goalList.single()
        val archived = goal.copy(id = 7, savedSum = 0.toBigDecimal(), openingAdjustment = 0.toBigDecimal(),
            archivedDay = "2026-11-15")
        val complete = book.copy(
            goalList = listOf(goal, archived),
            debtList = book.debtList.map { it.copy(dueDay = "2026-11-16") },
            expenseLimits = listOf(ExpenseLimit(4, "EUR", "300.01".toBigDecimal(), true)),
            loanChecks = listOf(LoanCheck(2, "2026-11-20")),
            goalSplitRule = GoalSplitRule(5, 7, 65),
            workOrders = listOf(WorkOrder(8, "Delivery", "EUR")),
            orderLinks = listOf(OrderLink(3, 8)),
        )
        assertEquals(complete, codec.decode(codec.encode(complete)).data)
        for (invalid in listOf(
            complete.copy(expenseLimits = complete.expenseLimits + complete.expenseLimits),
            complete.copy(expenseLimits = listOf(ExpenseLimit(77, "EUR", 1.toBigDecimal()))),
            complete.copy(workOrders = listOf(WorkOrder(8, "Delivery", "USD"))),
            complete.copy(orderLinks = listOf(OrderLink(3, 8), OrderLink(3, 8))),
            complete.copy(loanChecks = listOf(LoanCheck(2, "2026-11-31"))),
            complete.copy(loanChecks = listOf(LoanCheck(1, "2026-11-20"))),
            complete.copy(goalList = listOf(goal.copy(archivedDay = "2026-11-15"), archived)),
            complete.copy(goalDepositList = book.goalDepositList.map { it.copy(splitId = "bad") }),
            complete.copy(goalSplitRule = GoalSplitRule(5, 66, 70)),
        )) assertThrows(IllegalArgumentException::class.java) { codec.encode(invalid) }
    }

    @Test fun `optional first entry history round trips without changing the backup version`() {
        val data = fixture()
        val flags = FirstEntryHistory(finances = true, goals = true)
        val root = JsonParser.parseString(codec.encode(data, firstEntries = flags)).asJsonObject
        assertEquals(BackupCodec.VERSION, root.get("formatVersion").asInt)
        assertEquals(flags, codec.decode(root.toString()).firstEntries)
        root.remove("firstEntries")
        assertEquals(FirstEntryHistory(), codec.decode(root.toString()).firstEntries)
        assertEquals(data, codec.decode(root.toString()).data)
    }

    @Test fun `archived categories round trip and old backups keep their categories active`() {
        val data = fixture()
        val withArchive = data.copy(financeCategoryList = listOf(data.financeCategoryList.single().copy(archived = true)))
        val root = JsonParser.parseString(codec.encode(withArchive)).asJsonObject
        assertEquals(BackupCodec.VERSION, root.get("formatVersion").asInt)
        assertEquals(withArchive, codec.decode(root.toString()).data)

        val category = root.getAsJsonObject("data").getAsJsonArray("financeCategoryList")[0].asJsonObject
        category.remove("archived")
        assertEquals(data, codec.decode(root.toString()).data)

        category.addProperty("archived", "true")
        assertThrows(IllegalArgumentException::class.java) { codec.decode(root.toString()) }
    }

    @Test fun `a person photo travels with the right card and old copies still decode`() {
        val data = fixture()
        val jpeg = "/9j/2Q=="
        val withPhoto = data.copy(humanList = listOf(data.humanList.single().copy(photo = jpeg)))
        assertEquals(withPhoto, codec.decode(codec.encode(withPhoto)).data)
        assertNull(codec.decode(encoded()).data.humanList.single().photo)
        assertThrows(IllegalArgumentException::class.java) {
            codec.encode(data.copy(humanList = listOf(data.humanList.single().copy(photo = "/tmp/photo.jpg"))))
        }
    }
    @Test fun `v4 independent entries have unknown purpose`() {
        val root = JsonParser.parseString(encoded()).asJsonObject
        root.addProperty("formatVersion", 4)
        root.getAsJsonObject("data").getAsJsonArray("debtList")[0].asJsonObject.remove("recordedAsLoan")
        root.getAsJsonObject("data").getAsJsonArray("goalDepositList")[0].asJsonObject.remove("isInitial")
        assertFalse(codec.decode(root.toString()).data.debtList.single().recordedAsLoan)
    }
    @Test fun `v5 opening uses the creation instant and v6 respects an ordinary deposit at that instant`() {
        val goal = fixture().goalList.single().copy(savedSum = "0.2".toBigDecimal(), openingAdjustment = java.math.BigDecimal.ZERO)
        val deposit = fixture().goalDepositList.single().copy(isInitial = false)
        val data = fixture().copy(goalList = listOf(goal), goalDepositList = listOf(deposit))
        val root = JsonParser.parseString(codec.encode(data)).asJsonObject
        assertFalse(codec.decode(root.toString()).data.goalDepositList.single().isInitial)
        root.addProperty("formatVersion", 5)
        val row = root.getAsJsonObject("data").getAsJsonArray("goalDepositList")[0].asJsonObject
        row.remove("isInitial")
        assertTrue(codec.decode(root.toString()).data.goalDepositList.single().isInitial)
        row.addProperty("date", goal.creationDate.time + 1)
        assertFalse(codec.decode(root.toString()).data.goalDepositList.single().isInitial)
    }
    @Test fun `versioned timestamp and day survive locale and timezone changes`() {
        val text = encoded()
        val oldLocale = Locale.getDefault(); val oldZone = TimeZone.getDefault()
        try {
            for (language in listOf("en-US", "ru-RU", "de-DE", "fr-FR")) {
                Locale.setDefault(Locale.forLanguageTag(language))
                for (zone in listOf("Pacific/Kiritimati", "America/Los_Angeles")) {
                    TimeZone.setDefault(TimeZone.getTimeZone(zone))
                    assertEquals(fixture(), codec.decode(text).data)
                }
            }
        } finally { Locale.setDefault(oldLocale); TimeZone.setDefault(oldZone) }
    }
    @Test fun `legacy flat JSON keeps totals precision relations and raw calendar text`() {
        val previous = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            val old = JsonParser.parseString(Gson().toJson(fixture())).asJsonObject
            // Actual v1 used JSON numbers, without openingAdjustment or legacyDate.
            for ((table, fields) in mapOf("humanList" to listOf("sumDebt"), "debtList" to listOf("sum"), "financeList" to listOf("sum"), "goalList" to listOf("sum", "savedSum"), "goalDepositList" to listOf("sum"))) {
                old.getAsJsonArray(table).forEach { row ->
                    fields.forEach { field -> row.asJsonObject.addProperty(field, row.asJsonObject.get(field).asBigDecimal) }
                    row.asJsonObject.remove("openingAdjustment")
                }
            }
            old.getAsJsonArray("financeList").forEach { it.asJsonObject.remove("currency"); it.asJsonObject.remove("calendarDay") }
            old.getAsJsonArray("goalList").forEach { it.asJsonObject.remove("goalDay") }
            old.getAsJsonArray("goalDepositList").forEach { it.asJsonObject.remove("isInitial") }
            old.getAsJsonArray("debtList").forEach { listOf("cancelled", "dueDay", "reminderMinute", "reminderToken", "reminderDelivered", "recordedAsLoan").forEach(it.asJsonObject::remove) }
            old.getAsJsonArray("debtList")[0].asJsonObject.addProperty("date", "01/02/2024")
            old.getAsJsonArray("goalList")[0].asJsonObject.addProperty("photoPath", "/another/device/photo.jpg")
            val document = BackupCodec("GBP").decode(old.toString())
            assertTrue(document.legacy)
            assertEquals("GBP", document.data.financeList.single().currency)
            assertNull(document.data.financeList.single().calendarDay)
            assertNull(document.createdAt)
            assertEquals("01/02/2024", document.data.debtList.single().date)
            assertEquals("01/02/2024", document.data.debtList.single().legacyDate)
            assertEquals("0.01".toBigDecimal(), document.data.humanList.single().openingAdjustment)
            assertNull(document.data.goalList.single().photoPath)
            assertEquals(fixture().financeList.single().date.time / 1000 * 1000, document.data.financeList.single().date.time)
        } finally { TimeZone.setDefault(previous) }
    }
    @Test fun `v7 validates journal rows and older versions default to debts`() {
        val original = fixture()
        val person = original.humanList.single().copy(cardMode = CardMode.JOURNAL)
        val entry = JournalEntry(2, person.id, "-999999999999999999.99".toBigDecimal(),
            "2026-11-20", "Expense", "49d39d8c-c5c9-4e40-9a1e-09f4089c1dcd")
        val data = original.copy(humanList = listOf(person), journalEntryList = listOf(entry))
        val valid = codec.encode(data)
        val decoded = codec.decode(valid)
        assertEquals(data, decoded.data)
        assertEquals(7, decoded.recordCount)

        for (version in 2..6) {
            val root = JsonParser.parseString(encoded()).asJsonObject
            val payload = root.getAsJsonObject("data")
            payload.remove("journalEntryList")
            payload.getAsJsonArray("humanList")[0].asJsonObject.remove("cardMode")
            val debt = payload.getAsJsonArray("debtList")[0].asJsonObject
            if (version < 5) debt.remove("recordedAsLoan")
            if (version < 4) debt.remove("reminderDelivered")
            if (version < 3) debt.remove("cancelled")
            if (version < 6) payload.getAsJsonArray("goalDepositList")[0].asJsonObject.remove("isInitial")
            root.addProperty("formatVersion", version)
            val old = codec.decode(root.toString()).data
            assertEquals(CardMode.DEBTS, old.humanList.single().cardMode)
            assertTrue(old.journalEntryList.isEmpty())
            assertEquals(original.humanList.single().sumDebt, old.humanList.single().sumDebt)
        }

        for ((name, value) in listOf("day" to "2026-02-30", "amount" to "0",
            "amount" to "0.001", "requestId" to "invalid")) {
            val invalid = JsonParser.parseString(valid).asJsonObject
            invalid.getAsJsonObject("data").getAsJsonArray("journalEntryList")[0].asJsonObject.addProperty(name, value)
            assertThrows(IllegalArgumentException::class.java) { codec.decode(invalid.toString()) }
        }
        assertThrows(IllegalArgumentException::class.java) { codec.encode(data.copy(journalEntryList = listOf(entry.copy(humanId = 99)))) }
        assertThrows(IllegalArgumentException::class.java) { codec.encode(data.copy(journalEntryList = listOf(entry, entry))) }
        assertThrows(IllegalArgumentException::class.java) { codec.decode(valid.replace("JOURNAL", "INVALID_MODE")) }
    }

    @Test fun `unsupported corrupt and incomplete envelopes are rejected`() {
        val valid = encoded()
        val bad = listOf(
            valid.replace("\"formatVersion\":${BackupCodec.VERSION}", "\"formatVersion\":99"),
            valid.replace("\"recordCount\":6", "\"recordCount\":7"),
            valid.replace("\"calendarDay\":\"2026-11-15\"", "\"calendarDay\":\"2026-02-30\""),
            valid.replace("\"idHuman\":1", "\"idHuman\":99"),
            valid.replace("\"financeCategoryId\":4", "\"financeCategoryId\":99"),
            valid.replace("\"goalId\":5", "\"goalId\":99"),
            valid.replace("\"openingAdjustment\":\"0.01\"", "\"openingAdjustment\":\"0.02\""),
            valid.replace("\"state\":\"EXPENSE\"", "\"state\":\"unknown\""),
            valid.replace("\"name\":\"Person\"", "\"name\":null"),
            valid.replace("\"sum\":\"0.01\"", "\"sum\":0.01"),
            valid.replace("\"sum\":\"0.01\"", "\"sum\":\"NaN\""),
            valid.replace("\"sum\":\"0.01\"", "\"sum\":\"1e999\""),
            valid.replace("\"id\":1", "\"id\":1.5"),
            valid.replace("\"date\":1794700800123", "\"date\":null"),
            valid.replace("\"photos\":{\"5\":", "\"photos\":{\"99\":"),
            valid.replace("aW1hZ2U=", "not a photo"),
            valid.replace("\"color\":\"#123456\"", "\"color\":\"invalid\""),
            valid.dropLast(1), valid + "garbage", "{}", "[]", "null",
            valid.replace("\"recordCount\":6", "\"recordCount\":6,\"recordCount\":6"),
        )
        bad.forEachIndexed { index, text -> assertThrows(Exception::class.java, { codec.decode(text) }, "case $index: " + text.take(120)) }
    }
    @Test fun `duplicate row IDs are rejected before restore`() {
        val root = JsonParser.parseString(encoded()).asJsonObject
        val rows = root.getAsJsonObject("data").getAsJsonArray("debtList")
        rows.add(rows[0].deepCopy())
        root.addProperty("recordCount", 7)
        assertThrows(IllegalArgumentException::class.java) { codec.decode(root.toString()) }
    }
    @Test fun `all tables are mandatory even when empty`() {
        for (table in listOf("humanList", "debtList", "financeList", "financeCategoryList", "goalList", "goalDepositList", "journalEntryList")) {
            val root = JsonParser.parseString(encoded()).asJsonObject
            root.getAsJsonObject("data").remove(table)
            assertThrows(IllegalArgumentException::class.java) { codec.decode(root.toString()) }
        }
    }
}
