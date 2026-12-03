package entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.breckneck.deptbook.domain.model.JournalEntry
import java.math.BigDecimal

@Entity(
    tableName = "JournalEntry",
    foreignKeys = [ForeignKey(
        entity = Human::class,
        parentColumns = ["id"],
        childColumns = ["humanId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("humanId"), Index("requestId", unique = true)],
)
data class JournalEntryData(
    @PrimaryKey(autoGenerate = true) val id: Int,
    val humanId: Int,
    val amount: BigDecimal,
    val day: String,
    val comment: String?,
    val requestId: String,
) {
    fun toDomain() = JournalEntry(id, humanId, amount, day, comment, requestId)
}

fun JournalEntry.toEntity() = JournalEntryData(id, humanId, amount, day, comment, requestId)
