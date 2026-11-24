package com.breckneck.debtbook.settings.ads

internal enum class PaymentRoute { Robokassa, GooglePlay, Unavailable }

internal fun paymentRoute(playBuild: Boolean, playCountry: String?): PaymentRoute = when {
    !playBuild || playCountry == "RU" -> PaymentRoute.Robokassa
    playCountry?.matches(Regex("[A-Z]{2}")) == true && playCountry != "ZZ" -> PaymentRoute.GooglePlay
    else -> PaymentRoute.Unavailable
}
