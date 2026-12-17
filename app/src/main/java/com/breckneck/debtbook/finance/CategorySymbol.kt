package com.breckneck.debtbook.finance

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.breckneck.deptbook.domain.model.ExpensePreset
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.expensePreset
import com.breckneck.deptbook.domain.util.FinanceCategoryState

/** Only replace the original artwork. Edited categories keep their owner's choice. */
internal fun FinanceCategory.defaultSymbol(): ImageVector? {
    val template = expensePreset()
    if (template != null) {
        if (image != template.image || color != template.color) return null
        return when (template) {
            ExpensePreset.TRANSPORT -> Icons.Rounded.DirectionsBus
            ExpensePreset.SHOPPING -> Icons.Rounded.ShoppingBag
            ExpensePreset.DINING -> Icons.Rounded.Restaurant
            ExpensePreset.COMMUNICATIONS -> Icons.Rounded.PhoneIphone
        }
    }
    // The first eleven categories predate the Room preset flag.
    val originalDirection = if (id in 1..7) FinanceCategoryState.EXPENSE else FinanceCategoryState.INCOME
    if (state != originalDirection) return null
    fun original(label: String, emoji: Int, hex: String) = name == label && image == emoji && color == hex
    return when {
        id == 1 && original("Health", 0x2764, "#EF9A9A") -> Icons.Rounded.Favorite
        id == 2 && original("Entertainment", 0x1F3AC, "#CE93D8") -> Icons.Rounded.Movie
        id == 3 && original("Home", 0x1F3E0, "#9FA8DA") -> Icons.Rounded.Home
        id == 4 && original("Education", 0x1F393, "#81D4FA") -> Icons.Rounded.School
        id == 5 && original("Gifts", 0x1F381, "#80CBC4") -> Icons.Rounded.CardGiftcard
        id == 6 && original("Food", 0x1F37D, "#C5E1A5") -> Icons.Rounded.ShoppingBasket
        id == 7 && original("Other", 0x1F36D, "#FFF59D") -> Icons.Rounded.MoreHoriz
        id == 8 && original("Salary", 0x1F4B5, "#EF9A9A") -> Icons.Rounded.AccountBalanceWallet
        id == 9 && original("Gifts", 0x1F381, "#CE93D8") -> Icons.Rounded.CardGiftcard
        id == 10 && original("Investments", 0x1F4BC, "#CE93D8") -> Icons.Rounded.Work
        id == 11 && original("Other", 0x1F4CB, "#FFF59D") -> Icons.Rounded.MoreHoriz
        else -> null
    }
}
