package com.breckneck.debtbook.settings.ads

import javax.inject.Inject

internal class PaymentAvailability @Inject constructor() {
    suspend fun canPay() = supportsRobokassa(playBuild = false, playCountry = null)
}
