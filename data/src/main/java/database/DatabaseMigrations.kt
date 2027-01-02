package database


import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import com.breckneck.deptbook.domain.util.normalizeCurrencyCode
import com.breckneck.deptbook.domain.model.ExpensePreset
import com.breckneck.deptbook.domain.model.categoryNameKey
import java.math.BigDecimal

object DatabaseMigrations {
    val MIGRATION_5_11 = object : Migration(5 ,11) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("CREATE TABLE IF NOT EXISTS 'FinanceCategoryData' ('id' INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 'name' TEXT NOT NULL, 'state' INT NOT NULL, 'color' TEXT NOT NULL, 'image' INTEGER NOT NULL)")
            database.execSQL("CREATE TABLE IF NOT EXISTS 'FinanceData' ('id' INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 'sum' REAL NOT NULL, 'date' INTEGER NOT NULL, 'info' TEXT, 'financeCategoryId' INTEGER NOT NULL, FOREIGN KEY('financeCategoryId') REFERENCES 'FinanceCategoryData'('id') ON UPDATE NO ACTION ON DELETE CASCADE)")
            insertInitialFinanceCategoryData(database = database)
        }
    }

    val MIGRATION_11_12 = object: Migration(11, 12) {
        override fun migrate(database: SupportSQLiteDatabase) {
            val oldSequence = database.query("SELECT seq FROM sqlite_sequence WHERE name = 'Debt'").use { if (it.moveToFirst()) it.getLong(0) else 0L }
            database.execSQL("CREATE TABLE IF NOT EXISTS 'Debt_new'('id' INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 'sum' REAL NOT NULL, 'idHuman' INTEGER NOT NULL, 'info' TEXT, 'date' TEXT NOT NULL)")
            database.execSQL("INSERT INTO 'Debt_new' SELECT * FROM 'Debt'")
            database.execSQL("DROP TABLE IF EXISTS 'Debt'")
            database.execSQL("ALTER TABLE 'Debt_new' RENAME TO 'Debt'")
            database.execSQL("UPDATE sqlite_sequence SET seq = MAX(seq, ?) WHERE name = 'Debt'", arrayOf(oldSequence))
        }
    }

    val MIGRATION_12_13 = object: Migration(12, 13) {
        override fun migrate(database: SupportSQLiteDatabase) {
            val oldSequence = database.query("SELECT seq FROM sqlite_sequence WHERE name = 'Human'").use { if (it.moveToFirst()) it.getLong(0) else 0L }
            database.execSQL("CREATE TABLE IF NOT EXISTS 'Human_new'('id' INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 'name' TEXT NOT NULL, 'sumDebt' REAL NOT NULL, 'currency' TEXT NOT NULL)")
            database.execSQL("INSERT INTO 'Human_new' SELECT * FROM 'Human'")
            database.execSQL("DROP TABLE IF EXISTS 'Human'")
            database.execSQL("ALTER TABLE 'Human_new' RENAME TO 'Human'")
            database.execSQL("UPDATE sqlite_sequence SET seq = MAX(seq, ?) WHERE name = 'Human'", arrayOf(oldSequence))
        }
    }

    val MIGRATION_13_14 = object: Migration(13, 14) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("CREATE TABLE IF NOT EXISTS 'GoalData' ('id' INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 'name' TEXT NOT NULL, 'sum' REAL NOT NULL, 'savedSum' REAL NOT NULL, 'currency' TEXT NOT NULL, 'photoPath' TEXT, 'creationDate' INTEGER NOT NULL, 'goalDate' INTEGER)")
            database.execSQL("CREATE TABLE IF NOT EXISTS 'GoalDepositData' ('id' INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 'sum' REAL NOT NULL, 'date' INTEGER NOT NULL, 'goalId' INTEGER NOT NULL, FOREIGN KEY('goalId') REFERENCES 'GoalData'('id') ON UPDATE NO ACTION ON DELETE CASCADE)")
        }
    }

    fun insertInitialFinanceCategoryData(database: SupportSQLiteDatabase) {
        database.execSQL("INSERT OR IGNORE INTO 'FinanceCategoryData' ('id', 'name', 'state', 'color', 'image') VALUES ('1', 'Health', '1', '#EF9A9A', '0x2764')")
        database.execSQL("INSERT OR IGNORE INTO 'FinanceCategoryData' ('id', 'name', 'state', 'color', 'image') VALUES ('2', 'Entertainment', '1', '#CE93D8', '0x1F3AC')")
        database.execSQL("INSERT OR IGNORE INTO 'FinanceCategoryData' ('id', 'name', 'state', 'color', 'image') VALUES ('3', 'Home', '1', '#9FA8DA', '0x1F3E0')")
        database.execSQL("INSERT OR IGNORE INTO 'FinanceCategoryData' ('id', 'name', 'state', 'color', 'image') VALUES ('4', 'Education', '1', '#81D4FA', '0x1F393')")
        database.execSQL("INSERT OR IGNORE INTO 'FinanceCategoryData' ('id', 'name', 'state', 'color', 'image') VALUES ('5', 'Gifts', '1', '#80CBC4', '0x1F381')")
        database.execSQL("INSERT OR IGNORE INTO 'FinanceCategoryData' ('id', 'name', 'state', 'color', 'image') VALUES ('6', 'Food', '1', '#C5E1A5', '0x1F37D')")
        database.execSQL("INSERT OR IGNORE INTO 'FinanceCategoryData' ('id', 'name', 'state', 'color', 'image') VALUES ('7', 'Other', '1', '#FFF59D', '0x1F36D')")

        database.execSQL("INSERT OR IGNORE INTO 'FinanceCategoryData' ('id', 'name', 'state', 'color', 'image') VALUES ('8', 'Salary', '2', '#EF9A9A', '0x1F4B5')")
        database.execSQL("INSERT OR IGNORE INTO 'FinanceCategoryData' ('id', 'name', 'state', 'color', 'image') VALUES ('9', 'Gifts', '2', '#CE93D8', '0x1F381')")
        database.execSQL("INSERT OR IGNORE INTO 'FinanceCategoryData' ('id', 'name', 'state', 'color', 'image') VALUES ('10', 'Investments', '2', '#CE93D8', '0x1F4BC')")
        database.execSQL("INSERT OR IGNORE INTO 'FinanceCategoryData' ('id', 'name', 'state', 'color', 'image') VALUES ('11', 'Other', '2', '#FFF59D', '0x1F4CB')")
    }
    val MIGRATION_14_15 = object : Migration(14, 15) {
        override fun migrate(database: SupportSQLiteDatabase) {
            // Read every row before altering tables. Room wraps migration and validation in one transaction.
            val tables = listOf("Human", "Debt", "FinanceData", "GoalData", "GoalDepositData")
            val rows = tables.associateWith { table ->
                database.query("SELECT * FROM `$table`").use { cursor ->
                    buildList<MutableMap<String, Any?>> {
                        while (cursor.moveToNext()) {
                            add(cursor.columnNames.mapIndexed { index, column ->
                                column to when {
                                    cursor.isNull(index) -> null
                                    column in listOf("sum", "sumDebt", "savedSum") -> {
                                        val value = cursor.getDouble(index)
                                        require(value.isFinite()) { "Invalid legacy amount; migration cancelled" }
                                        BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
                                    }
                                    column in listOf("id", "idHuman", "financeCategoryId", "goalId", "creationDate", "goalDate") ||
                                        (column == "date" && table != "Debt") -> cursor.getLong(index)
                                    else -> cursor.getString(index)
                                }
                            }.toMap().toMutableMap())
                        }
                    }
                }
            }
            val sequences = database.query("SELECT name, seq FROM sqlite_sequence").use { cursor ->
                buildMap { while (cursor.moveToNext()) put(cursor.getString(0), cursor.getLong(1)) }
            }
            fun amount(row: Map<String, Any?>, key: String) = BigDecimal(row[key] as String)
            rows.getValue("Human").forEach { human ->
                val operations = rows.getValue("Debt").filter { it["idHuman"] == human["id"] }
                    .fold(BigDecimal.ZERO) { total, row -> total + amount(row, "sum") }
                human["openingAdjustment"] = MoneyPolicy.stored(amount(human, "sumDebt") - operations)
            }
            rows.getValue("GoalData").forEach { goal ->
                val operations = rows.getValue("GoalDepositData").filter { it["goalId"] == goal["id"] }
                    .fold(BigDecimal.ZERO) { total, row -> total + amount(row, "sum") }
                goal["openingAdjustment"] = MoneyPolicy.stored(amount(goal, "savedSum") - operations)
            }
            rows.getValue("Debt").forEach { debt ->
                val original = debt["date"] as String
                debt["legacyDate"] = original
                debt["date"] = LedgerDate.canonical(original) ?: original
            }
            // Children first prevents ON DELETE CASCADE from discarding data.
            for (table in listOf("FinanceData", "GoalDepositData", "Debt", "Human", "GoalData"))
                database.execSQL("DROP TABLE `$table`")
            database.execSQL("CREATE TABLE Human (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, sumDebt TEXT NOT NULL, currency TEXT NOT NULL, openingAdjustment TEXT NOT NULL)")
            database.execSQL("CREATE TABLE Debt (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sum TEXT NOT NULL, idHuman INTEGER NOT NULL, info TEXT, date TEXT NOT NULL, legacyDate TEXT)")
            database.execSQL("CREATE TABLE FinanceData (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sum TEXT NOT NULL, date INTEGER NOT NULL, info TEXT, financeCategoryId INTEGER NOT NULL, FOREIGN KEY(financeCategoryId) REFERENCES FinanceCategoryData(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            database.execSQL("CREATE TABLE GoalData (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, sum TEXT NOT NULL, savedSum TEXT NOT NULL, currency TEXT NOT NULL, photoPath TEXT, creationDate INTEGER NOT NULL, goalDate INTEGER, openingAdjustment TEXT NOT NULL)")
            database.execSQL("CREATE TABLE GoalDepositData (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sum TEXT NOT NULL, date INTEGER NOT NULL, goalId INTEGER NOT NULL, FOREIGN KEY(goalId) REFERENCES GoalData(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            for (table in listOf("Human", "GoalData", "Debt", "FinanceData", "GoalDepositData")) {
                for (row in rows.getValue(table)) {
                    val columns = row.keys.joinToString(",") { "`$it`" }
                    val placeholders = row.keys.joinToString(",") { "?" }
                    database.execSQL("INSERT INTO `$table` ($columns) VALUES ($placeholders)", row.values.toTypedArray())
                }
                sequences[table]?.let { sequence ->
                    database.execSQL("DELETE FROM sqlite_sequence WHERE name = ?", arrayOf(table))
                    database.execSQL("INSERT INTO sqlite_sequence(name, seq) VALUES (?, ?)", arrayOf<Any>(table, sequence))
                }
            }
        }
    }
    fun migration15To16(legacyFinanceCurrency: String) = object : Migration(15, 16) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE FinanceData ADD COLUMN currency TEXT NOT NULL DEFAULT 'USD'")
            db.execSQL("UPDATE FinanceData SET currency = ?", arrayOf(legacyFinanceCurrency))
            db.execSQL("ALTER TABLE FinanceData ADD COLUMN calendarDay TEXT")
            db.execSQL("ALTER TABLE GoalData ADD COLUMN goalDay TEXT")
        }
    }
    val MIGRATION_16_17 = object : Migration(16, 17) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Every historical row remains an independent original operation.
            db.execSQL("ALTER TABLE Debt ADD COLUMN repaymentOfId INTEGER")
            db.execSQL("ALTER TABLE Debt ADD COLUMN operationId TEXT")
            db.execSQL("ALTER TABLE Debt ADD COLUMN cancelled INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE UNIQUE INDEX index_Debt_operationId ON Debt(operationId)")
            db.execSQL("CREATE INDEX index_Debt_repaymentOfId ON Debt(repaymentOfId)")
        }
    }

    val MIGRATION_17_18 = object : Migration(17, 18) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE Debt ADD COLUMN dueDay TEXT")
            db.execSQL("ALTER TABLE Debt ADD COLUMN reminderMinute INTEGER")
            db.execSQL("ALTER TABLE Debt ADD COLUMN reminderToken TEXT")
            db.execSQL("ALTER TABLE Debt ADD COLUMN reminderDelivered INTEGER NOT NULL DEFAULT 0")
        }
    }

    val MIGRATION_18_19 = object : Migration(18, 19) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE Debt ADD COLUMN recordedAsLoan INTEGER NOT NULL DEFAULT 0")
        }
    }

    val MIGRATION_19_20 = object : Migration(19, 20) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE GoalDepositData ADD COLUMN isInitial INTEGER NOT NULL DEFAULT 0")
            // Only v19 wrote an opening deposit with the exact timestamp of its parent goal.
            if (db.version == 19) {
                db.execSQL("""
                    UPDATE GoalDepositData SET isInitial = 1
                    WHERE id IN (SELECT MIN(id) FROM GoalDepositData GROUP BY goalId)
                      AND CAST(sum AS NUMERIC) > 0
                      AND EXISTS (SELECT 1 FROM GoalData g WHERE g.id = goalId
                                  AND g.creationDate = GoalDepositData.date AND g.openingAdjustment = '0')
                """.trimIndent())
            }
        }
    }

    val MIGRATION_20_21 = object : Migration(20, 21) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE Human ADD COLUMN photo TEXT")
        }
    }

    val MIGRATION_21_22 = object : Migration(21, 22) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (table in listOf("Human", "FinanceData", "GoalData")) {
                val currencies = db.query("SELECT DISTINCT currency FROM `$table`").use { cursor ->
                    buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
                }
                for (stored in currencies) {
                    val code = normalizeCurrencyCode(stored)
                    if (code != stored) {
                        db.execSQL("UPDATE `$table` SET currency = ? WHERE currency = ?", arrayOf(code, stored))
                    }
                }
            }
        }
    }

    val MIGRATION_22_23 = object : Migration(22, 23) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE Human ADD COLUMN cardMode TEXT NOT NULL DEFAULT 'DEBTS'")
            db.execSQL("""
                CREATE TABLE JournalEntry (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    humanId INTEGER NOT NULL,
                    amount TEXT NOT NULL,
                    day TEXT NOT NULL,
                    comment TEXT,
                    requestId TEXT NOT NULL,
                    FOREIGN KEY(humanId) REFERENCES Human(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX index_JournalEntry_humanId ON JournalEntry(humanId)")
            db.execSQL("CREATE UNIQUE INDEX index_JournalEntry_requestId ON JournalEntry(requestId)")
        }
    }

    val MIGRATION_23_24 = object : Migration(23, 24) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE FinanceCategoryData ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE INDEX index_FinanceData_financeCategoryId ON FinanceData(financeCategoryId)")
        }
    }

    val MIGRATION_24_25 = object : Migration(24, 25) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE FinanceCategoryData ADD COLUMN preset INTEGER NOT NULL DEFAULT 0")
            addExpensePresets(db)
        }
    }

    val MIGRATION_25_26 = object : Migration(25, 26) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE ExpenseLimitData (
                    categoryId INTEGER NOT NULL, currency TEXT NOT NULL, amount TEXT NOT NULL,
                    PRIMARY KEY(categoryId, currency),
                    FOREIGN KEY(categoryId) REFERENCES FinanceCategoryData(id) ON DELETE CASCADE
                )
            """.trimIndent())
        }
    }

    // Called only for a fresh database or the one-time upgrade. Archived names also
    // count as occupied, and an explicit deletion must survive subsequent opens.
    internal fun addExpensePresets(db: SupportSQLiteDatabase) {
        val occupied = db.query("SELECT name FROM FinanceCategoryData WHERE state = 1").use { rows ->
            buildSet { while (rows.moveToNext()) add(categoryNameKey(rows.getString(0))) }
        }
        for (preset in ExpensePreset.entries) {
            if (preset.keys.any { it in occupied }) continue
            db.execSQL(
                "INSERT INTO FinanceCategoryData (name, state, color, image, preset) VALUES (?, 1, ?, ?, 1)",
                arrayOf<Any>(preset.english, preset.color, preset.image),
            )
        }
    }

    val MIGRATION_26_27 = object : Migration(26, 27) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Demo #157 also called its schema 26. Room ignores extra tables during
            // migration validation; accepting them would silently omit data on backup.
            db.query("""
                SELECT 1 FROM sqlite_master WHERE type = 'table' AND name IN
                    ('GoalSplitRuleData', 'LoanCheckData', 'OrderLinkData', 'WorkOrderData')
            """.trimIndent()).use { check(!it.moveToFirst()) { "Incompatible demo schema" } }
            db.execSQL("""
                CREATE TABLE BankAccount (
                    id TEXT NOT NULL PRIMARY KEY, bank TEXT NOT NULL, alias TEXT NOT NULL,
                    currency TEXT NOT NULL, mask TEXT NOT NULL, hidden INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("""
                CREATE TABLE BankBatch (
                    id TEXT NOT NULL PRIMARY KEY, accountId TEXT, digest TEXT NOT NULL,
                    source TEXT NOT NULL, created INTEGER NOT NULL,
                    FOREIGN KEY(accountId) REFERENCES BankAccount(id)
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX index_BankBatch_accountId ON BankBatch(accountId)")
            db.execSQL("CREATE UNIQUE INDEX index_BankBatch_digest ON BankBatch(digest)")
            db.execSQL("""
                CREATE TABLE BankEntry (
                    id TEXT NOT NULL PRIMARY KEY, batchId TEXT NOT NULL, accountId TEXT NOT NULL,
                    day TEXT NOT NULL, amount TEXT NOT NULL, currency TEXT NOT NULL, income INTEGER NOT NULL,
                    merchant TEXT NOT NULL, externalId TEXT, kind TEXT NOT NULL, transferRef TEXT,
                    originalAmount TEXT, originalCurrency TEXT, state TEXT NOT NULL, financeId INTEGER,
                    createdFinance INTEGER NOT NULL, snapshot TEXT, parentId TEXT, pairId TEXT,
                    FOREIGN KEY(batchId) REFERENCES BankBatch(id),
                    FOREIGN KEY(accountId) REFERENCES BankAccount(id),
                    FOREIGN KEY(financeId) REFERENCES FinanceData(id) ON DELETE SET NULL,
                    FOREIGN KEY(pairId) REFERENCES BankEntry(id) DEFERRABLE INITIALLY DEFERRED,
                    FOREIGN KEY(parentId) REFERENCES BankEntry(id) DEFERRABLE INITIALLY DEFERRED
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX index_BankEntry_batchId ON BankEntry(batchId)")
            db.execSQL("CREATE INDEX index_BankEntry_accountId_externalId ON BankEntry(accountId, externalId)")
            db.execSQL("CREATE INDEX index_BankEntry_currency_amount_income_day ON BankEntry(currency, amount, income, day)")
            db.execSQL("CREATE INDEX index_BankEntry_transferRef ON BankEntry(transferRef)")
            db.execSQL("CREATE UNIQUE INDEX index_BankEntry_financeId ON BankEntry(financeId)")
            db.execSQL("CREATE INDEX index_BankEntry_parentId ON BankEntry(parentId)")
            db.execSQL("CREATE UNIQUE INDEX index_BankEntry_pairId ON BankEntry(pairId)")
            db.execSQL("CREATE TABLE BankEpoch (id INTEGER NOT NULL PRIMARY KEY, token TEXT NOT NULL)")
            db.execSQL("CREATE VIEW `BudgetFinance` AS ${entity.BUDGET_QUERY}")
        }
    }

    fun forCurrency(currency: String) = arrayOf(
        MIGRATION_5_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15,
        migration15To16(currency), MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20,
        MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25, MIGRATION_25_26,
        MIGRATION_26_27,
    )

    val ALL = forCurrency("USD")
}
