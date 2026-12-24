package com.breckneck.deptbook.domain.usecase.Human

import com.breckneck.deptbook.domain.repository.HumanRepository
import com.breckneck.deptbook.domain.util.MoneyDisplay
import java.math.BigDecimal
import java.util.Locale

class GetAllDebtsSumUseCase(private val humanRepository: HumanRepository) {
    fun execute(firstCurrency: String, secondCurrency: String, locale: Locale): Pair<String, String> {
        val positive = mutableListOf<String>()
        val negative = mutableListOf<String>()
        for (code in listOf(firstCurrency, secondCurrency)) {
            val amounts = humanRepository.getAllDebtsSum(currency = code)
            val incoming = amounts.filter { it.signum() > 0 }.fold(BigDecimal.ZERO, BigDecimal::add)
            val outgoing = amounts.filter { it.signum() < 0 }.fold(BigDecimal.ZERO, BigDecimal::add)
            if (incoming.signum() != 0) positive += MoneyDisplay.withCode(incoming, code, locale, signed = true)
            if (outgoing.signum() != 0) negative += MoneyDisplay.withCode(outgoing, code, locale)
        }
        return positive.joinToString("\n") to negative.joinToString("\n")
    }
}
