package com.breckneck.deptbook.domain.usecase.Human

import java.math.BigDecimal

import com.breckneck.deptbook.domain.repository.HumanRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.mockito.Mockito.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.Locale

class GetAllDebtsSumUseCaseTest {
    val humanRepository = mock<HumanRepository>()

    @AfterEach
    fun tearDown() {
        Mockito.reset(humanRepository)
    }

    @Test
    fun `FIRST CURRENCY should return the same data as in repository`() {
        val currencyTestData = "RUB"
        val debtsTestData = listOf("100.0".toBigDecimal().stripTrailingZeros(), -"100.0".toBigDecimal().stripTrailingZeros())
        `when`(humanRepository.getAllDebtsSum(currencyTestData)).thenReturn(debtsTestData)

        val useCase = GetAllDebtsSumUseCase(humanRepository = humanRepository)
        val actual = useCase.execute(currencyTestData, "EUR", Locale.US)
        val expected = Pair("+RUB\u00a0100", "-RUB\u00a0100")
        Assertions.assertEquals(expected, actual)
        Mockito.verify(humanRepository, Mockito.times(2)).getAllDebtsSum(currency = anyString())
    }

    @Test
    fun `SECOND CURRENCY should return the same data as in repository`() {
        val currencyTestData = "EUR"
        val debtsTestData = listOf("100.0".toBigDecimal().stripTrailingZeros(), -"100.0".toBigDecimal().stripTrailingZeros())
        `when`(humanRepository.getAllDebtsSum(currencyTestData)).thenReturn(debtsTestData)
        val useCase = GetAllDebtsSumUseCase(humanRepository = humanRepository)
        val actual = useCase.execute("RUB", currencyTestData, Locale.US)
        val expected = Pair("+EUR\u00a0100", "-EUR\u00a0100")
        Assertions.assertEquals(expected, actual)
        Mockito.verify(humanRepository, Mockito.times(2)).getAllDebtsSum(currency = anyString())
    }

    @Test
    fun `BOTH CURRENCIES should return the same data as in repository`() {
        val firstCurrencyTestData = "EUR"
        val secondCurrencyTestData = "RUB"
        val firstCurrencyDebtsTestData = listOf("100.0".toBigDecimal().stripTrailingZeros(), -"100.0".toBigDecimal().stripTrailingZeros())
        val secondCurrencyDebtsTestData = listOf("200.0".toBigDecimal().stripTrailingZeros(), -"200.0".toBigDecimal().stripTrailingZeros())
        `when`(humanRepository.getAllDebtsSum(firstCurrencyTestData)).thenReturn(
            firstCurrencyDebtsTestData
        )
        `when`(humanRepository.getAllDebtsSum(secondCurrencyTestData)).thenReturn(
            secondCurrencyDebtsTestData
        )

        val useCase = GetAllDebtsSumUseCase(humanRepository = humanRepository)
        val actual =
            useCase.execute(firstCurrencyTestData, secondCurrencyTestData, Locale.US)
        val expected = Pair("+EUR\u00a0100\n+RUB\u00a0200", "-EUR\u00a0100\n-RUB\u00a0200")
        Assertions.assertEquals(expected, actual)
        Mockito.verify(humanRepository, Mockito.times(2)).getAllDebtsSum(currency = anyString())
    }
}
