package entity

import java.math.BigDecimal

import androidx.room.ColumnInfo
import androidx.room.Entity
import com.breckneck.deptbook.domain.model.CardMode
import com.breckneck.deptbook.domain.model.HumanDomain
import com.breckneck.deptbook.domain.util.normalizeCurrencyCode
import androidx.room.PrimaryKey

@Entity
data class Human(
    @PrimaryKey(autoGenerate = true)
    var id: Int,
    var name: String,
    var sumDebt: BigDecimal,
    var currency: String,
    var openingAdjustment: BigDecimal = sumDebt,
    val photo: String? = null,
    @ColumnInfo(defaultValue = "'DEBTS'")
    val cardMode: String = CardMode.DEBTS.name,
) {
    fun toDomain() = HumanDomain(id, name, sumDebt, currency, openingAdjustment, photo, CardMode.valueOf(cardMode))
}

fun HumanDomain.toEntity() = Human(id, name, sumDebt, normalizeCurrencyCode(currency), openingAdjustment, photo, cardMode.name)
