package com.breckneck.deptbook.domain.backup

import com.breckneck.deptbook.domain.bank.BankAccount
import com.breckneck.deptbook.domain.bank.BankBatch
import com.breckneck.deptbook.domain.bank.BankEntry
import com.breckneck.deptbook.domain.bank.validateBankData
import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import com.breckneck.deptbook.domain.util.RepaymentPolicy
import com.breckneck.deptbook.domain.util.DebtReminderPolicy
import com.google.gson.*
import java.io.StringWriter
import java.math.BigDecimal
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Portable, explicit wire contract. Legacy flat JSON is read-only compatibility input. */
class BackupCodec(private val legacyFinanceCurrency: String = "USD") {
    data class Document(
        val data: AppDataLists,
        val createdAt: Long?,
        val photos: Map<Int, String>,
        val legacy: Boolean,
        val firstEntries: FirstEntryHistory = FirstEntryHistory(),
    ) {
        val recordCount: Int get() = count(data)
    }
    private val gson = GsonBuilder().disableHtmlEscaping()
        .registerTypeAdapter(BigDecimal::class.java, JsonSerializer<BigDecimal> { value, _, _ -> JsonPrimitive(MoneyPolicy.stored(value)) })
        .registerTypeAdapter(Date::class.java, JsonSerializer<Date> { value, _, _ -> JsonPrimitive(value.time) })
        .create()

    fun encode(
        data: AppDataLists,
        photos: Map<Int, String> = emptyMap(),
        createdAt: Long = System.currentTimeMillis(),
        firstEntries: FirstEntryHistory = FirstEntryHistory(),
    ): String {
        // Drop the growable writer before validating the immutable document.
        val content = writeDocument(data, photos, createdAt, firstEntries)
        readDocument(content, data)
        return content
    }

    private fun writeDocument(
        data: AppDataLists, photos: Map<Int, String>, createdAt: Long, firstEntries: FirstEntryHistory,
    ): String {
        val version = when {
            data.hasBankData -> VERSION
            data.expenseLimits.isNotEmpty() -> LIMIT_VERSION
            else -> BASE_VERSION
        }
        // Stream each table directly. Large statements otherwise hold a Gson
        // object tree for every observation while verifying the output again.
        // Near the 50k import limit, reserve once. Growing and copying the
        // backing UTF-16 array can otherwise exhaust a 192 MiB heap.
        val buffer = if (data.bankEntries.size >= 30_000) StringWriter(MAX_CHARACTERS) else StringWriter()
        gson.newJsonWriter(buffer).use { writer ->
            writer.beginObject()
            writer.name("format").value(FORMAT)
            writer.name("formatVersion").value(version)
            writer.name("createdAt").value(createdAt)
            writer.name("recordCount").value(count(data))
            writer.name("data").beginObject()
            fun table(name: String, rows: List<*>) {
                require(rows.size <= MAX_RECORDS)
                writer.name(name).beginArray()
                rows.forEach { row ->
                    gson.toJson(row, requireNotNull(row).javaClass, writer)
                    require(buffer.buffer.length <= MAX_CHARACTERS) { "Backup too large" }
                }
                writer.endArray()
            }
            table("humanList", data.humanList)
            table("debtList", data.debtList)
            table("financeList", data.financeList)
            table("financeCategoryList", data.financeCategoryList)
            table("goalList", data.goalList)
            table("goalDepositList", data.goalDepositList)
            table("journalEntryList", data.journalEntryList)
            if (version >= LIMIT_VERSION) table("expenseLimits", data.expenseLimits)
            if (version == VERSION) {
                table("bankAccounts", data.bankAccounts)
                table("bankBatches", data.bankBatches)
                table("bankEntries", data.bankEntries)
            }
            writer.endObject()
            writer.name("photos").beginObject()
            photos.forEach { (id, content) -> writer.name(id.toString()).value(content) }
            writer.endObject()
            if (firstEntries.hasAny) {
                writer.name("firstEntries").beginObject()
                writer.name("finances").value(firstEntries.finances)
                writer.name("debts").value(firstEntries.debts)
                writer.name("goals").value(firstEntries.goals)
                writer.endObject()
            }
            writer.endObject()
        }
        return buffer.toString()
    }

    fun decode(content: String): Document = readDocument(content, null)

    private fun readDocument(content: String, original: AppDataLists?): Document {
        require(content.length <= MAX_CHARACTERS) { "Backup too large" }
        val accounts = mutableListOf<BankAccount>()
        val batches = mutableListOf<BankBatch>()
        val entries = mutableListOf<BankEntry>()
        val versionedFinances = mutableListOf<Finance>()
        // The same strict reader handles exports and imports. On export only,
        // share identical records already resident in the source snapshot.
        val root = parseStrict(content, mapOf(
            "financeList" to { row ->
                val decoded = row.finance(false)
                val source = original?.financeList?.getOrNull(versionedFinances.size)
                versionedFinances.add(source?.takeIf { it == decoded } ?: decoded)
            },
            "bankAccounts" to { row ->
                accounts.add(BankAccount(row.string("id"), row.string("bank"), row.string("alias"),
                    row.string("currency"), row.string("mask"), row.boolean("hidden")))
            },
            "bankBatches" to { row ->
                batches.add(BankBatch(row.string("id"), row.optionalString("accountId"), row.string("digest"),
                    row.string("source"), row.long("created")))
            },
            "bankEntries" to { row ->
                val decoded = BankEntry(
                    row.string("id"), row.string("batchId"), row.string("accountId"), row.string("day"),
                    row.money("amount", false), row.string("currency"), row.boolean("income"),
                    row.string("merchant"), row.optionalString("externalId"), row.string("kind"),
                    row.optionalString("transferRef"),
                    if (row.has("originalAmount")) row.money("originalAmount", false) else null,
                    row.optionalString("originalCurrency"), row.string("state"),
                    if (row.has("financeId")) row.integer("financeId") else null, row.boolean("createdFinance"),
                    row.optionalString("snapshot"), row.optionalString("parentId"), row.optionalString("pairId"),
                )
                val source = original?.bankEntries?.getOrNull(entries.size)
                entries.add(source?.takeIf { it == decoded } ?: decoded)
            },
        )).let { require(it.isJsonObject); it.asJsonObject }
        val legacy = !root.has("format") && !root.has("formatVersion")
        val version = if (legacy) 0 else root.integer("formatVersion")
        val payload: JsonObject
        val created: Long?
        if (legacy) { payload = root; created = null } else {
            require(root.string("format") == FORMAT && version in 2..VERSION) { "Unsupported backup version" }
            created = root.long("createdAt").also { require(it > 0) }
            payload = root.get("data").let { require(it?.isJsonObject == true); it.asJsonObject }
        }
        val humans = payload.rows("humanList").map { row ->
            val photo = if (version >= 6) row.optionalString("photo")?.also {
                require(it.startsWith("/9j/") && it.length % 4 == 0 && PHOTO_BASE64.matches(it)) { "Invalid person photo" }
            } else null
            val mode = if (version >= 7) CardMode.valueOf(row.string("cardMode")) else CardMode.DEBTS
            HumanDomain(row.id(), row.string("name"), row.money("sumDebt", legacy), row.string("currency"),
                if (legacy) BigDecimal.ZERO else row.money("openingAdjustment", false), photo, mode)
        }
        val debts = payload.rows("debtList").map { row ->
            if (version < 3) require(listOf("repaymentOfId", "operationId", "cancelled").none { row.has(it) }) { "Repayment fields need backup v3" }
            if (version < 4) require(listOf("dueDay", "reminderMinute", "reminderToken", "reminderDelivered").none { row.has(it) }) { "Reminder fields need backup v4" }
            if (version < 5) require(!row.has("recordedAsLoan")) { "Loan origin needs backup v5" }
            val rawDate = row.string("date")
            DebtDomain(row.id(), row.money("sum", legacy), row.integer("idHuman"), row.optionalString("info"),
                if (legacy) LedgerDate.canonical(rawDate) ?: rawDate else rawDate,
                if (legacy) rawDate else row.optionalString("legacyDate"),
                if (version >= 3 && row.has("repaymentOfId")) row.integer("repaymentOfId") else null,
                if (version >= 3) row.optionalString("operationId") else null,
                if (version >= 3) row.boolean("cancelled") else false,
                if (version >= 4) row.optionalDay("dueDay") else null,
                if (version >= 4 && row.has("reminderMinute")) row.integer("reminderMinute") else null,
                if (version >= 4) row.optionalString("reminderToken") else null,
                if (version >= 4) row.boolean("reminderDelivered") else false,
                version >= 5 && row.boolean("recordedAsLoan"))
        }
        val categories = payload.rows("financeCategoryList").map { row ->
            val color = row.string("color")
            require(Regex("#[0-9a-fA-F]{6}(?:[0-9a-fA-F]{2})?").matches(color)) { "Invalid category color" }
            val image = row.integer("image")
            require(Character.isValidCodePoint(image)) { "Invalid category image" }
            FinanceCategory(row.id(), row.string("name"),
                FinanceCategoryState.entries.firstOrNull { it.name == row.string("state") }
                    ?: throw IllegalArgumentException("Invalid category state"), color, image,
                archived = row.has("archived") && row.boolean("archived"),
                preset = row.has("preset") && row.boolean("preset"))
        }
        val finances = if (legacy) {
            require(!root.has("data")) { "Unexpected nested payload" }
            payload.rows("financeList").map { it.finance(true) }
        } else {
            require(payload.has("financeList")) { "Missing finance table" }
            versionedFinances
        }
        val goals = payload.rows("goalList").map { row ->
            Goal(row.id(), row.string("name"), row.money("sum", legacy), row.money("savedSum", legacy),
                row.string("currency"), if (legacy) null else row.optionalString("photoPath"),
                row.date("creationDate", legacy)!!, row.date("goalDate", legacy, optional = true),
                if (legacy) BigDecimal.ZERO else row.money("openingAdjustment", false), row.optionalDay("goalDay"))
        }
        val deposits = payload.rows("goalDepositList").map { row ->
            if (version < 6) require(!row.has("isInitial")) { "Opening savings need backup v6" }
            GoalDeposit(row.id(), row.money("sum", legacy), row.date("date", legacy)!!, row.integer("goalId"),
                isInitial = version >= 6 && row.boolean("isInitial"))
        }
        val journalEntries = if (version >= 7) payload.rows("journalEntryList").map { row ->
            JournalEntry(row.id(), row.integer("humanId"), row.money("amount", false), row.string("day"),
                row.optionalString("comment"), row.string("requestId"))
        } else emptyList()
        if (version < VERSION) {
            require(BANK_TABLES.all { !payload.has(it) || (legacy && payload.rows(it).isEmpty()) }) {
                "Bank data requires backup v9"
            }
        }
        val limits = if (version >= LIMIT_VERSION) {
            // A separate development build used v8 for a larger set of tables. Never drop them on restore.
            require(payload.keySet() == (if (version == VERSION) LIMIT_TABLES + BANK_TABLES else LIMIT_TABLES)) { "Incompatible backup tables" }
            payload.rows("expenseLimits").map { row ->
                ExpenseLimit(row.integer("categoryId"), row.string("currency"), row.money("amount", false))
            }
        } else {
            require(!payload.has("expenseLimits") || payload.rows("expenseLimits").isEmpty()) {
                "Monthly limits require backup v8"
            }
            emptyList()
        }
        fun unique(ids: List<Int>): Set<Int> {
            require(ids.all { it > 0 } && ids.distinct().size == ids.size) { "Duplicate or invalid IDs" }
            return ids.toSet()
        }
        val humanIds = unique(humans.map { it.id }); unique(debts.map { it.id })
        val categoryIds = unique(categories.map { it.id }); unique(finances.map { it.id })
        val goalIds = unique(goals.map { it.id }); unique(deposits.map { it.id })
        require(debts.all { it.idHuman in humanIds } && finances.all { it.financeCategoryId in categoryIds } && deposits.all { it.goalId in goalIds }) { "Broken backup references" }
        RepaymentPolicy.validate(debts)
        debts.forEach(DebtReminderPolicy::validate)
        val debtTotals = debts.groupBy { it.idHuman }.mapValues { (_, rows) -> rows.fold(BigDecimal.ZERO) { total, row -> total + row.effectiveSum } }
        val depositsByGoal = deposits.groupBy { it.goalId }
        val oldOpeningIds = mutableSetOf<Int>()
        humans.forEach {
            val total = debtTotals[it.id] ?: BigDecimal.ZERO
            if (legacy) it.openingAdjustment = (it.sumDebt - total).stripTrailingZeros()
            else require(it.sumDebt.compareTo(it.openingAdjustment + total) == 0) { "Inconsistent debt total" }
        }
        goals.forEach { goal ->
            val rows = depositsByGoal[goal.id].orEmpty()
            val total = rows.fold(BigDecimal.ZERO) { sum, row -> sum + row.sum }
            if (legacy) goal.openingAdjustment = (goal.savedSum - total).stripTrailingZeros()
            else require(goal.savedSum.compareTo(goal.openingAdjustment + total) == 0) { "Inconsistent savings total" }
            if (version == 5 && goal.openingAdjustment.signum() == 0) {
                val first = rows.minByOrNull { it.id }
                if (first != null && first.date == goal.creationDate && first.sum.signum() > 0) oldOpeningIds.add(first.id)
            }
            val opening = rows.filter { it.isInitial }
            require(opening.size <= 1 && opening.all { it.sum.signum() > 0 && it.date == goal.creationDate }) { "Invalid opening savings" }
        }
        val history = if (oldOpeningIds.isEmpty()) deposits else deposits.map { it.copy(isInitial = it.id in oldOpeningIds) }
        val data = AppDataLists(humans, debts, finances, categories, goals, history, journalEntries, limits,
            accounts, batches, entries)
        data.validateBankData()
        data.validateJournal()
        data.validateExpenseLimits()
        val photos = mutableMapOf<Int, String>()
        if (!legacy) {
            require(root.integer("recordCount") == count(data)) { "Invalid record count" }
            val photoObject = root.get("photos").let { require(it?.isJsonObject == true); it.asJsonObject }
            photoObject.entrySet().forEach { (key, value) ->
                val id = key.toIntOrNull()
                require(id != null && id in goalIds && key == id.toString() && value.isJsonPrimitive && value.asJsonPrimitive.isString)
                val encoded = value.asString
                require(encoded.isNotEmpty() && encoded.length <= MAX_PHOTO_CHARACTERS && Regex("[A-Za-z0-9+/]*={0,2}").matches(encoded))
                require(encoded.length % 4 == 0)
                photos[id] = encoded
            }
            require(goals.all { it.photoPath == null }) { "Local photo paths are not portable" }
        }
        // The v7 envelope allows optional fields. Earlier readers ignore this metadata.
        val firstEntries = if (!legacy && root.has("firstEntries")) {
            val flags = root.get("firstEntries").let { require(it.isJsonObject); it.asJsonObject }
            FirstEntryHistory(flags.boolean("finances"), flags.boolean("debts"), flags.boolean("goals"))
        } else {
            FirstEntryHistory()
        }
        return Document(data, created, photos, legacy, firstEntries)
    }

    private fun JsonObject.finance(legacy: Boolean) = Finance(id(), money("sum", legacy), date("date", legacy)!!,
        optionalString("info"), integer("financeCategoryId"), if (legacy) legacyFinanceCurrency else string("currency"),
        optionalDay("calendarDay"))

    private fun parseStrict(content: String, streamed: Map<String, (JsonObject) -> Unit>): JsonElement {
        val reader = com.google.gson.stream.JsonReader(content.reader()).apply { isLenient = false }
        fun read(depth: Int, payload: Boolean = false): JsonElement {
            require(depth <= 30) { "Backup nesting too deep" }
            return when (reader.peek()) {
                com.google.gson.stream.JsonToken.BEGIN_OBJECT -> JsonObject().apply {
                    reader.beginObject()
                    while (reader.hasNext()) {
                        val name = reader.nextName()
                        require(!has(name)) { "Duplicate JSON field" }
                        val consume = if (payload) streamed[name] else null
                        if (consume == null) {
                            add(name, read(depth + 1, depth == 0 && name == "data"))
                        } else {
                            require(reader.peek() == com.google.gson.stream.JsonToken.BEGIN_ARRAY) { "Invalid table" }
                            reader.beginArray()
                            var size = 0
                            while (reader.hasNext()) {
                                require(++size <= MAX_RECORDS)
                                val row = read(depth + 2)
                                require(row.isJsonObject)
                                consume(row.asJsonObject)
                            }
                            reader.endArray()
                            add(name, JsonArray()) // Retain the key for schema and duplicate-field checks.
                        }
                    }
                    reader.endObject()
                }
                com.google.gson.stream.JsonToken.BEGIN_ARRAY -> JsonArray().apply {
                    reader.beginArray()
                    while (reader.hasNext()) { require(size() < MAX_RECORDS); add(read(depth + 1)) }
                    reader.endArray()
                }
                com.google.gson.stream.JsonToken.STRING -> JsonPrimitive(reader.nextString())
                com.google.gson.stream.JsonToken.NUMBER -> {
                    val number = reader.nextString()
                    require(number.length <= 220)
                    JsonPrimitive(BigDecimal(number))
                }
                com.google.gson.stream.JsonToken.BOOLEAN -> JsonPrimitive(reader.nextBoolean())
                com.google.gson.stream.JsonToken.NULL -> { reader.nextNull(); JsonNull.INSTANCE }
                else -> throw IllegalArgumentException("Invalid JSON")
            }
        }
        return reader.use { read(0).also { require(reader.peek() == com.google.gson.stream.JsonToken.END_DOCUMENT) } }
    }

    private fun JsonObject.optionalDay(name: String): String? = optionalString(name)?.also {
        require(LedgerDate.canonical(it) == it) { "Invalid calendar day" }
    }
    private fun JsonObject.rows(name: String): List<JsonObject> = get(name).let { value ->
        require(value?.isJsonArray == true) { "Missing table" }
        require(value.asJsonArray.size() <= MAX_RECORDS)
        value.asJsonArray.map { require(it.isJsonObject); it.asJsonObject }
    }
    private fun JsonObject.string(name: String): String = get(name).let {
        require(it != null && it.isJsonPrimitive && it.asJsonPrimitive.isString) { "Missing string" }
        it.asString.also { text -> require(text.length <= MAX_FIELD_CHARACTERS) }
    }
    private fun JsonObject.optionalString(name: String): String? =
        if (!has(name) || get(name).isJsonNull) null else string(name)
    private fun JsonObject.long(name: String): Long = get(name).let {
        require(it != null && it.isJsonPrimitive && it.asJsonPrimitive.isNumber && INTEGER.matches(it.asString)) { "Missing integer" }
        it.asString.toLong()
    }
    private fun JsonObject.integer(name: String): Int = long(name).also { require(it in Int.MIN_VALUE..Int.MAX_VALUE) }.toInt()
    private fun JsonObject.id() = integer("id")
    private fun JsonObject.boolean(name: String): Boolean = get(name).let {
        require(it != null && it.isJsonPrimitive && it.asJsonPrimitive.isBoolean) { "Missing boolean" }
        it.asBoolean
    }
    private fun JsonObject.money(name: String, legacy: Boolean): BigDecimal = get(name).let {
        require(it != null && it.isJsonPrimitive &&
            (if (legacy) it.asJsonPrimitive.isNumber else it.asJsonPrimitive.isString)) { "Missing decimal amount" }
        require(it.asString.length <= 220)
        if (!legacy) require(DECIMAL.matches(it.asString))
        BigDecimal(it.asString).also(MoneyPolicy::stored).stripTrailingZeros()
    }
    private fun JsonObject.date(name: String, legacy: Boolean, optional: Boolean = false): Date? {
        val value = get(name)
        if (optional && (value == null || value.isJsonNull)) return null
        require(value != null && value.isJsonPrimitive) { "Missing date" }
        if (value.asJsonPrimitive.isNumber) return Date(long(name)).also {
            require(it.time in -62135596800000L..253402300799999L)
        }
        require(legacy && value.asJsonPrimitive.isString) { "Invalid date representation" }
        // CLDR can use a narrow non-breaking space before AM/PM.
        val text = value.asString.replace('\u202f', ' ')
        require(text.length <= 100)
        val candidates = mutableSetOf<Long>()
        val patterns = listOf("MMM d, yyyy, h:mm:ss a", "MMM d, yyyy h:mm:ss a", "MMM d, yyyy HH:mm:ss", "dd.MM.yyyy, HH:mm:ss", "d MMM yyyy, HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")
        for (locale in listOf(Locale.US, Locale.forLanguageTag("ru"), Locale.GERMANY, Locale.FRANCE)) {
            for (pattern in patterns) {
                val parser = SimpleDateFormat(pattern, locale).apply {
                    isLenient = false
                    // Old Gson strings without an offset represent a local time with unknown zone.
                    // Use the legacy device zone; this limitation is surfaced before legacy import.
                    if (pattern.endsWith("'Z'")) timeZone = TimeZone.getTimeZone("UTC")
                }
                val position = ParsePosition(0)
                parser.parse(text, position)?.takeIf { position.index == text.length }?.let { candidates += it.time }
            }
        }
        require(candidates.size == 1) { "Ambiguous or invalid legacy timestamp" }
        return Date(candidates.single())
    }
    companion object {
        const val BASE_VERSION = 7
        private const val LIMIT_VERSION = 8
        const val VERSION = 9
        private val BANK_TABLES = setOf("bankAccounts", "bankBatches", "bankEntries")
        private val LIMIT_TABLES = setOf(
            "humanList", "debtList", "financeCategoryList", "financeList",
            "goalList", "goalDepositList", "journalEntryList", "expenseLimits",
        )
        const val FORMAT = "SimpleDebtBackup"
        const val MAX_CHARACTERS = 32 * 1024 * 1024
        const val MAX_PHOTO_CHARACTERS = 8 * 1024 * 1024
        const val MAX_PERSON_PHOTO_CHARACTERS = 64 * 1024
        private const val MAX_FIELD_CHARACTERS = MAX_PERSON_PHOTO_CHARACTERS
        const val MAX_RECORDS = 100_000
        private val INTEGER = Regex("-?[0-9]+")
        private val DECIMAL = Regex("-?[0-9]+(?:\\.[0-9]+)?")
        private val PHOTO_BASE64 = Regex("[A-Za-z0-9+/]*={0,2}")
        fun count(data: AppDataLists): Int = data.humanList.size + data.debtList.size + data.financeList.size + data.financeCategoryList.size + data.goalList.size + data.goalDepositList.size + data.journalEntryList.size + data.expenseLimits.size +
            data.bankAccounts.size + data.bankBatches.size + data.bankEntries.size
    }
}
