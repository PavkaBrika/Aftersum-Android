package com.breckneck.deptbook.domain.usecase.Human

import java.math.BigDecimal

import com.breckneck.deptbook.domain.model.CardMode
import com.breckneck.deptbook.domain.model.HumanDomain
import com.breckneck.deptbook.domain.repository.HumanRepository

class SetHumanUseCase(private val humanRepository: HumanRepository) {

    fun execute(
        name: String,
        sumDebt: BigDecimal,
        currency: String,
        photo: String? = null,
        cardMode: CardMode = CardMode.DEBTS,
    ) {
        humanRepository.insertHuman(HumanDomain(name = name, sumDebt = sumDebt, currency = currency, id = 0,
            photo = photo, cardMode = cardMode))
    }
}
