package entity

import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.util.normalizeCurrencyCode
import java.math.BigDecimal
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.Date

@Entity
data class GoalData(
    @PrimaryKey(autoGenerate = true)
    val id: Int,
    var name: String,
    var sum: BigDecimal,
    var savedSum: BigDecimal,
    var currency: String,
    var photoPath: String?,
    var creationDate: Date,
    var goalDate: Date?,
    var openingAdjustment: BigDecimal = savedSum,
    var goalDay: String? = null,
    val archivedDay: String? = null,
) {
    fun toDomain() = Goal(
        id, name, sum, savedSum, currency, photoPath, creationDate, goalDate, openingAdjustment, goalDay, archivedDay,
    )
}

fun Goal.toEntity() = GoalData(
    id, name, sum, savedSum, normalizeCurrencyCode(currency), photoPath, creationDate, goalDate,
    openingAdjustment, goalDay, archivedDay,
)
