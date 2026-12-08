package entity

import java.math.BigDecimal

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Date

@Entity(
    foreignKeys = [ForeignKey(
        entity = FinanceCategoryData::class,
        parentColumns = ["id"],
        childColumns = ["financeCategoryId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("financeCategoryId")],
)
data class FinanceData(
    @PrimaryKey(autoGenerate = true)
    var id: Int,
    var sum: BigDecimal,
    var date: Date,
    var info: String?,
    var financeCategoryId: Int,
    @androidx.room.ColumnInfo(defaultValue = "'USD'")
    var currency: String = "USD",
    var calendarDay: String? = null,
)
