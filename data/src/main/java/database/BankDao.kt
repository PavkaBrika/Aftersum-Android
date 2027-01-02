package database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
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
        require(batch.source == "csv" && batch.accountId == null)
        insertCsvBatchData(BankBatchData(batch))
    }

    // Deliberately emit on updates too, even when the total number is unchanged.
    @Query("""
        SELECT (SELECT COUNT(*) FROM BankAccount) + (SELECT COUNT(*) FROM BankBatch)
             + (SELECT COUNT(*) FROM BankEntry) + (SELECT COUNT(*) FROM FinanceData)
             + (SELECT COUNT(*) FROM FinanceCategoryData) + (SELECT COUNT(*) FROM BankEpoch)
    """)
    abstract fun observeChanges(): kotlinx.coroutines.flow.Flow<Int>

    @Query("SELECT * FROM BankAccount")
    abstract suspend fun accounts(): List<BankAccount>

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

    suspend fun insertAccount(account: BankAccount) = insertAccountData(BankAccountData(account))
    suspend fun updateAccount(account: BankAccount) = check(updateAccountData(BankAccountData(account)) == 1)
    suspend fun insertBatch(batch: BankBatch) = insertBatchData(BankBatchData(batch))
    suspend fun updateBatch(batch: BankBatch) = check(updateBatchData(BankBatchData(batch)) == 1)
    suspend fun insertEntry(entry: BankEntry) = insertEntryData(listOf(BankEntryData(entry)))
    suspend fun insertEntries(entries: List<BankEntry>) = insertEntryData(entries.map(::BankEntryData))
    suspend fun updateEntry(entry: BankEntry) = check(updateEntryData(BankEntryData(entry)) == 1)
}
