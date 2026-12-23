package entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import util.FinanceCategoryStateData

@Entity
data class FinanceCategoryData(
    @PrimaryKey(autoGenerate = true)
    var id: Int,
    var name: String,
    var state: FinanceCategoryStateData,
    var color: String,
    var image: Int,
    @ColumnInfo(defaultValue = "0")
    val archived: Boolean = false,
    @ColumnInfo(defaultValue = "0")
    val preset: Boolean = false,
)
