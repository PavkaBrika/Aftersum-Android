package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.FinanceCategoryState
import java.util.Locale

private val categoryWhitespace = Regex("[\\s\\p{Z}]+")
private val turkish = Locale.forLanguageTag("tr")

fun categoryNameKey(name: String): String {
    val text = name.trim().split(categoryWhitespace).joinToString(" ")
    // Dotted and dotless I have different case pairs. Limit this rule to known
    // Turkish labels so unrelated custom names keep their original comparison.
    if ('İ' in text || 'I' in text) {
        val key = text.lowercase(turkish)
        if (ExpensePreset.entries.any { it.turkishKey == key }) return key
    }
    return text.lowercase(Locale.ROOT)
}

// Room and backups store the English name. The UI reads Android resources.
// Keep past translations as aliases so imports and upgrades are independent of the UI locale.
enum class ExpensePreset(
    val english: String,
    val color: String,
    val image: Int,
    turkishLabel: String,
    vararg aliases: String,
) {
    TRANSPORT(
        "Transport", "#90CAF9", 0x1F68C, "Ulaşım",
        "Transportation", "Транспорт", "Verkehr", "Transports", "Transporte", "Көлік",
        "Trasporti", "Transportasi", "यातायात", "Đi lại",
        "المواصلات", "交通", "Doprava", "Liikenne", "交通費", "교통", "Vervoer",
    ),
    SHOPPING(
        "Shopping", "#F48FB1", 0x1F6CD, "Alışveriş",
        "Покупки", "Einkäufe", "Einkaufen", "Achats", "Compras", "Сауда", "Zakupy",
        "Acquisti", "Belanja", "खरीदारी", "Mua sắm",
        "التسوّق", "購物", "Nákupy", "Ostokset", "買い物", "쇼핑", "Winkelen",
    ),
    DINING(
        "Cafés and restaurants", "#FFCC80", 0x1F37D, "Kafe ve restoranlar",
        "Cafes and restaurants", "Cafes & restaurants", "Cafés & restaurants",
        "Кафе и рестораны", "Cafés und Restaurants", "Cafés et restaurants",
        "Cafes und Restaurants", "Cafes et restaurants", "Cafés y restaurantes", "Cafés e restaurantes",
        "Кафе мен мейрамхана", "Кафе й ресторани", "Kawiarnie i restauracje", "Bar e ristoranti",
        "Kafe dan restoran", "कैफ़े और रेस्तराँ", "Quán cà phê và nhà hàng",
        "المقاهي والمطاعم", "咖啡廳與餐廳", "Kavárny a restaurace", "Caféer og restauranter", "Kahvilat ja ravintolat",
        "カフェ・外食", "카페·외식", "Kafeer og restauranter", "Cafés en restaurants", "Kaféer och restauranger",
    ),
    COMMUNICATIONS(
        "Communications", "#80DEEA", 0x1F4F1, "İletişim",
        "Связь", "Kommunikation", "Comunicaciones", "Comunicações", "Байланыс", "Зв’язок",
        "Łączność", "Comunicazioni", "Komunikasi", "संचार", "Liên lạc",
        "الاتصالات", "通訊", "Telefon a internet", "Telefoni og internet", "Puhelin ja internet", "通信費", "통신",
        "Internett og telefon", "Telecom", "Tele och internet",
    );

    internal val turkishKey = turkishLabel.lowercase(turkish)
    val keys: Set<String> = buildSet {
        add(turkishKey)
        add(english.lowercase(Locale.ROOT))
        aliases.mapTo(this) { it.lowercase(Locale.ROOT) }
    }
}

fun FinanceCategory.expensePreset(): ExpensePreset? =
    if (preset && state == FinanceCategoryState.EXPENSE) ExpensePreset.entries.find { it.english == name } else null
