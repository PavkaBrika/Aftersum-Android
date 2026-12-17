package com.breckneck.debtbook.overview

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import java.math.BigDecimal

internal const val demoDay = "2026-11-20"

internal enum class Example { MANY, MIXED, CALM, EMPTY, FINANCE, GOALS, DEBTS, SETTLED, ANNA, SAVING, CURRENCIES }

internal fun overviewExample(example: Example, today: String = demoDay, photo: String? = null): OverviewSnapshot {
    val people = mutableListOf<HumanDomain>()
    val rows = mutableListOf<DebtDomain>()
    val goals = mutableListOf<Goal>()
    val groups = mutableListOf<FinanceCategoryWithFinances>()
    val snapshot = OverviewSnapshot(people, rows, emptyMap(), goals, groups)
    if (example == Example.EMPTY) return snapshot
    val many = example == Example.MANY
    val calm = example == Example.CALM
    val noon = requireNotNull(LedgerDate.localDate(today))
    fun goal(name: String, target: Int, saved: Int, offset: Int, code: String = "RUB", cover: String? = null) {
        goals += Goal(goals.size + 1, name, target.toBigDecimal(), saved.toBigDecimal(), code, cover,
            noon, null, goalDay = today.shiftDays(offset))
    }
    if (example !in listOf(Example.FINANCE, Example.DEBTS, Example.SETTLED)) {
        goal("Наушники",18000,12000,if (calm) 26 else 6)
        if (example !in listOf(Example.ANNA, Example.SAVING))
            goal("Поездка",500,320,if (many || example == Example.MIXED) -1 else 101,"EUR",photo)
        if (many) {
            goal("Учебники",5000,4500,0)
            goal("Кресло",21000,17000,1)
            goal("Палатка",8000,2400,4)
            goal("Объектив",720,510,7,"EUR")
        }
        if (example == Example.GOALS) {
            goal("Велосипед",45000,37200,-2)
            return snapshot
        }
    }
    fun loan(person: String, purpose: String, sum: Int, offset: Int?, code: String = "RUB", paid: Int = 0) {
        val id = people.size + 1
        val repayment = if (example == Example.SETTLED) sum else paid
        people += HumanDomain(id, person, (sum - repayment).toBigDecimal(), code, BigDecimal.ZERO)
        val original = DebtDomain(rows.size + 1, sum.toBigDecimal(), id, purpose, today.shiftDays(-30),
            dueDay = offset?.let(today::shiftDays), recordedAsLoan = true)
        rows += original
        if (repayment != 0) rows += DebtDomain(rows.size + 1, (-repayment).toBigDecimal(), id,
            null, today, repaymentOfId = original.id, operationId = "overview-payment-$id")
    }
    if (example == Example.ANNA) loan("Анна Соколова","Аренда",16000,0,paid=3600)
    else if (example !in listOf(Example.SAVING, Example.FINANCE)) {
        loan("Михаил Орлов","Билеты",-4200,if (calm) 13 else -2)
        loan("Анна Соколова","Аренда",16000,if (calm) 16 else if (many) 0 else 1,paid=3600)
        loan("Алексей Волков","Курс",80,if (many) 7 else null,"USD")
        loan("Софья Миронова","Отель",-65,if (calm) 18 else 4,"EUR")
        if (many) {
            loan("Ирина","Бронь",3200,-1)
            loan("ИП Ким","Доставка",-850,1)
            loan("@liza","Такси",480,1)
            loan("Alex Lee","Подарок",-1500,2)
            loan("Юлия","Билеты",2700,2)
            loan("Илья","Закупки",990,3)
            loan("Полина","Книги",-1740,3)
            loan("Кирилл","Аренда авто",-7600,4)
            loan("Мария","Концерт",2400,5)
            loan("Иван","Поездка",-3600,6)
            loan("Вера","Доставка",680,7)
        }
    }
    if (example == Example.DEBTS) return snapshot
    fun finance(code: String, income: Int, vararg expenses: Pair<Int,Int>) {
        fun add(direction: FinanceCategoryState, entries: List<Pair<Int,Int>>) {
            val category = FinanceCategory(groups.size + 1, code, direction, "", 0)
            groups += FinanceCategoryWithFinances(category, financeList = entries.mapTo(mutableListOf()) { (d, amount) ->
                Finance(0, amount.toBigDecimal(), noon, null, category.id, code, today.shiftDays(d - 20))
            })
        }
        add(FinanceCategoryState.EXPENSE, expenses.toList())
        add(FinanceCategoryState.INCOME, listOf(5 to income))
    }
    finance("RUB",74000,1 to 350,3 to 560,4 to 280,6 to 720,8 to 600,9 to 180,10 to 440,
        12 to 520,13 to 620,15 to 230,17 to 610,18 to 270,20 to 350,20 to 120)
    finance("USD",600,1 to 12,4 to 19,6 to 47,12 to 55,16 to 15,19 to 32)
    finance("EUR",360,2 to 16,5 to 24,8 to 18,12 to 22,16 to 19,20 to 27)
    if (example == Example.CURRENCIES) {
        listOf("GBP","VND","THB","KZT","AED","CNY","CHF").forEachIndexed { i, code ->
            finance(code, 500, 18 to 130)
            loan(code,"",35,10 + i,code)
        }
    }
    return snapshot
}

@Preview(locale = "ru", widthDp = 390, heightDp = 844)
@Composable private fun DeadlinesPreview() = Demo(Example.MANY, false)

@Preview(locale = "ru", widthDp = 390, heightDp = 844)
@Composable private fun SummaryPreview() = Demo(Example.CALM, true)

@Composable
private fun Demo(example: Example, dark: Boolean) {
    DebtBookTheme(darkTheme = dark) {
        val data = OverviewData(overviewExample(example), demoDay, "RUB")
        OverviewScreen(OverviewState(data, greeting = Greeting(DayPart.DAY, 0)), PaddingValues(),
            false, 0, {}, {}, {}, {})
    }
}
