package entity

import androidx.room.DatabaseView
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.breckneck.deptbook.domain.bank.BankAccount
import com.breckneck.deptbook.domain.bank.BankBatch
import com.breckneck.deptbook.domain.bank.BankEntry

@Entity(tableName = "BankAccount", primaryKeys = ["id"])
data class BankAccountData(@Embedded val account: BankAccount)

@Entity(
    tableName = "BankBatch",
    primaryKeys = ["id"],
    foreignKeys = [
        ForeignKey(BankAccountData::class, parentColumns = ["id"], childColumns = ["accountId"]),
    ],
    indices = [Index("accountId"), Index("digest", unique = true)],
)
data class BankBatchData(@Embedded val batch: BankBatch)

@Entity(
    tableName = "BankEntry",
    primaryKeys = ["id"],
    foreignKeys = [
        ForeignKey(BankBatchData::class, parentColumns = ["id"], childColumns = ["batchId"]),
        ForeignKey(BankAccountData::class, parentColumns = ["id"], childColumns = ["accountId"]),
        ForeignKey(FinanceData::class, parentColumns = ["id"], childColumns = ["financeId"], onDelete = ForeignKey.SET_NULL),
        // A transfer may refer to a peer inserted later in the same transaction.
        ForeignKey(BankEntryData::class, parentColumns = ["id"], childColumns = ["pairId"], deferred = true),
        ForeignKey(BankEntryData::class, parentColumns = ["id"], childColumns = ["parentId"], deferred = true),
    ],
    indices = [
        Index("batchId"), Index("accountId", "externalId"),
        Index("currency", "amount", "income", "day"), Index("transferRef"),
        Index("financeId", unique = true), Index("parentId"), Index("pairId", unique = true),
    ],
)
data class BankEntryData(@Embedded val entry: BankEntry)

/** Device approvals are bound to this generation. Explicit restore always discards it. */
@Entity
data class BankEpoch(@PrimaryKey val id: Int = 1, val token: String)

internal const val BUDGET_QUERY = "SELECT f.* FROM FinanceData AS f WHERE NOT EXISTS " +
    "(SELECT 1 FROM BankEntry AS b WHERE b.financeId = f.id AND b.state = 'transfer')"

@DatabaseView(BUDGET_QUERY)
data class BudgetFinance(@Embedded val finance: FinanceData)
