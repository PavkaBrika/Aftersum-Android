package database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.breckneck.deptbook.domain.backup.BackupCodec
import com.breckneck.deptbook.domain.bank.validate
import com.breckneck.deptbook.domain.bank.BankAccount
import com.breckneck.deptbook.domain.bank.BankBatch
import com.breckneck.deptbook.domain.bank.BankEntry
import entity.BankAccountData
import entity.BankBatchData
import entity.BankEntryData
import entity.BankEpoch
import entity.FinanceCategoryData
import entity.FinanceData
import java.util.UUID

@Dao
abstract class BankDao {
    @Query("SELECT token FROM BankEpoch WHERE id = 1")
    protected abstract suspend fun currentEpoch(): String?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun initializeEpoch(epoch: BankEpoch)

    @Transaction
    open suspend fun epoch(): String = currentEpoch() ?: run {
        initializeEpoch(BankEpoch(token = UUID.randomUUID().toString()))
        checkNotNull(currentEpoch())
    }

    @Query("SELECT EXISTS(SELECT 1 FROM BankBatch WHERE digest = :digest)")
    abstract fun hasDigest(digest: String): Boolean

    @Insert
    protected abstract fun insertCsvBatchData(row: BankBatchData)

    fun insertCsvBatch(batch: BankBatch) {
        batch.validate()
        require(batch.source == "csv")
        insertCsvBatchData(BankBatchData(batch))
    }

    // Deliberately emit on updates too, even when the total number is unchanged.
    @Query("""
        SELECT (SELECT COUNT(*) FROM BankAccount) + (SELECT COUNT(*) FROM BankBatch)
             + (SELECT COUNT(*) FROM BankEntry) + (SELECT COUNT(*) FROM FinanceData)
             + (SELECT COUNT(*) FROM FinanceCategoryData) + (SELECT COUNT(*) FROM BankEpoch)
    """)
    abstract fun observeChanges(): kotlinx.coroutines.flow.Flow<Int>

    @Query("""
        SELECT e.financeId AS financeId, a.alias AS alias,
               (b.source = 'push' AND NOT EXISTS (
                   SELECT 1 FROM BankEntry evidence
                   JOIN BankBatch file ON file.id = evidence.batchId
                   WHERE evidence.parentId = e.id AND file.source = 'file'
               )) AS unverified
        FROM BankEntry e
        JOIN BankAccount a ON a.id = e.accountId
        JOIN BankBatch b ON b.id = e.batchId
        WHERE e.state = 'budget' AND e.financeId IS NOT NULL
    """)
    abstract fun sourceLabels(): kotlinx.coroutines.flow.Flow<List<BankSourceLabel>>

    @Query("SELECT * FROM BankAccount")
    abstract suspend fun accounts(): List<BankAccount>

    @Query("SELECT * FROM BankAccount WHERE id = :id")
    abstract suspend fun account(id: String): BankAccount?

    @Query("SELECT * FROM FinanceCategoryData WHERE id = :id AND archived = 0")
    abstract suspend fun activeCategory(id: Int): FinanceCategoryData?

    // A notification without a stable ID can only be auto-posted when there is
    // no plausible match. A single hit suffices, even for identical purchases.
    // Both directions matter because a credit can be the other leg of a transfer.
    @Query("""
        SELECT EXISTS(
            SELECT 1 FROM BankEntry
            WHERE currency = :currency AND amount = :amount AND income IN (0, 1)
              AND day BETWEEN :first AND :last
        )
    """)
    abstract suspend fun nearbyBankEntry(currency: String, amount: String, first: String, last: String): Boolean

    // Room writes MoneyPolicy.stored strings, including on the REAL -> TEXT
    // migration. Also accept legacy decimals with redundant fractional zeros.
    // Never cast amounts to SQLite REAL or NUMERIC, even for equality.
    @Query("""
        SELECT EXISTS(
            SELECT 1 FROM FinanceData
            WHERE currency = :currency
              AND (calendarDay BETWEEN :first AND :last
                  OR (calendarDay IS NULL AND date >= :start AND date < :end))
              AND (sum = :amount OR (instr(sum, '.') > 0 AND rtrim(rtrim(sum, '0'), '.') = :amount))
        )
    """)
    abstract suspend fun nearbyFinance(
        currency: String, amount: String, first: String, last: String, start: Long, end: Long,
    ): Boolean

    @Query("SELECT * FROM BankBatch")
    abstract suspend fun batches(): List<BankBatch>

    @Query("SELECT * FROM BankEntry")
    abstract suspend fun entries(): List<BankEntry>

    @Query("SELECT * FROM FinanceData")
    abstract suspend fun finances(): List<FinanceData>

    @Query("SELECT * FROM FinanceCategoryData")
    abstract suspend fun categories(): List<FinanceCategoryData>

    @Insert
    abstract suspend fun insertFinance(data: FinanceData): Long

    @Insert
    abstract suspend fun insertFinances(rows: List<FinanceData>): List<Long>

    @Query("DELETE FROM FinanceData WHERE id = :id")
    abstract suspend fun deleteFinance(id: Int)

    @Insert
    protected abstract suspend fun insertAccountData(row: BankAccountData)

    @Update
    protected abstract suspend fun updateAccountData(row: BankAccountData): Int

    @Insert
    protected abstract suspend fun insertBatchData(row: BankBatchData)

    @Update
    protected abstract suspend fun updateBatchData(row: BankBatchData): Int

    @Insert
    protected abstract suspend fun insertEntryData(rows: List<BankEntryData>)

    @Update
    protected abstract suspend fun updateEntryData(row: BankEntryData): Int

    @Query("DELETE FROM BankEntry WHERE id = :id")
    abstract suspend fun deleteEntry(id: String)

    @Query("DELETE FROM BankBatch WHERE id = :id")
    abstract suspend fun deleteBatch(id: String)

    suspend fun insertAccount(account: BankAccount) = insertAccountData(BankAccountData(account.apply { validate() }))
    suspend fun updateAccount(account: BankAccount) = check(updateAccountData(BankAccountData(account.apply { validate() })) == 1)
    suspend fun insertBatch(batch: BankBatch) = insertBatchData(BankBatchData(batch.apply { validate() }))
    suspend fun updateBatch(batch: BankBatch) = check(updateBatchData(BankBatchData(batch.apply { validate() })) == 1)
    suspend fun insertEntry(entry: BankEntry) = insertEntries(listOf(entry))
    suspend fun insertEntries(entries: List<BankEntry>) = insertEntryData(entries.map { BankEntryData(it.apply { validate() }) })
    suspend fun updateEntry(entry: BankEntry) = check(updateEntryData(BankEntryData(entry.apply { validate() })) == 1)

    // Guard a prospective import inside its transaction. SQL computes conservative
    // upper bounds for JSON keys, scalar fields and escaped free text without
    // materializing another copy of the book. Six characters cover a JSON escape.
    // Merchant labels reject control characters, so even a quoted slash or
    // line separator uses at most twice its UTF-8 byte length.
    @Query("""
        SELECT COUNT(*) AS rowsCount, SUM(112 + 6 * LENGTH(CAST(name || currency AS BLOB))
            + LENGTH(sumDebt) + LENGTH(openingAdjustment) + IFNULL(LENGTH(photo), 0) + 64) AS chars FROM Human
        UNION ALL SELECT COUNT(*), SUM(400 + LENGTH(sum) + 6 * LENGTH(CAST(date || IFNULL(info, '')
            || IFNULL(legacyDate, '') || IFNULL(operationId, '') || IFNULL(reminderToken, '') AS BLOB))) FROM Debt
        UNION ALL SELECT COUNT(*), SUM(136 + LENGTH(sum) + 6 * LENGTH(CAST(IFNULL(info, '') AS BLOB))
            + CASE WHEN currency GLOB '[A-Z][A-Z][A-Z]' THEN 3 ELSE 6 * LENGTH(CAST(currency AS BLOB)) END) FROM FinanceData
        UNION ALL SELECT COUNT(*), SUM(180 + 6 * LENGTH(CAST(name AS BLOB))) FROM FinanceCategoryData
        UNION ALL SELECT COUNT(*), SUM(256 + LENGTH(sum) + LENGTH(savedSum) + LENGTH(openingAdjustment)
            + 6 * LENGTH(CAST(name || currency AS BLOB))) FROM GoalData
        UNION ALL SELECT COUNT(*), SUM(128 + LENGTH(sum)) FROM GoalDepositData
        UNION ALL SELECT COUNT(*), SUM(160 + LENGTH(amount)
            + 6 * LENGTH(CAST(IFNULL(comment, '') || requestId AS BLOB))) FROM JournalEntry
        UNION ALL SELECT COUNT(*), SUM(96 + LENGTH(amount) + 6 * LENGTH(CAST(currency AS BLOB))) FROM ExpenseLimitData
        UNION ALL SELECT COUNT(*), SUM(336 + 6 * LENGTH(CAST(bank || alias AS BLOB))) FROM BankAccount
        UNION ALL SELECT COUNT(*), SUM(180 + LENGTH(id) + IFNULL(LENGTH(accountId), 0)) FROM BankBatch
        UNION ALL SELECT COUNT(*), SUM(174 + LENGTH(id || batchId || accountId || amount)
            + 2 * LENGTH(CAST(merchant AS BLOB))
            + CASE WHEN externalId IS NULL THEN 0 ELSE 80 END
            + CASE WHEN transferRef IS NULL THEN 0 ELSE 81 END
            + CASE WHEN originalAmount IS NULL THEN 0 ELSE 48 + LENGTH(originalAmount) END
            + CASE WHEN financeId IS NULL THEN 0 ELSE 24 END
            + CASE WHEN snapshot IS NULL THEN 0 ELSE 78 END
            + IFNULL(14 + LENGTH(parentId), 0) + IFNULL(12 + LENGTH(pairId), 0)) FROM BankEntry
    """)
    protected abstract fun backupSizes(): List<BackupSize>

    @Query("SELECT photoPath FROM GoalData WHERE photoPath IS NOT NULL")
    protected abstract fun photoPaths(): List<String>

    fun ensureCsvCapacity() {
        val sizes = backupSizes()
        require(sizes.all { it.rowsCount <= BackupCodec.MAX_RECORDS })
        var chars = 1024L + sizes.sumOf { it.chars ?: 0L }
        for (path in photoPaths()) {
            val bytes = java.io.File(path).length()
            val encodedLength = ((bytes + 2) / 3) * 4
            require(encodedLength <= BackupCodec.MAX_PHOTO_CHARACTERS)
            chars += encodedLength
        }
        require(chars <= BackupCodec.MAX_CHARACTERS) { "Import exceeds backup capacity" }
    }

    fun ensureCapacity() = ensureCsvCapacity()
}

data class BackupSize(val rowsCount: Int, val chars: Long?)

data class BankSourceLabel(val financeId: Int, val alias: String, val unverified: Boolean)
