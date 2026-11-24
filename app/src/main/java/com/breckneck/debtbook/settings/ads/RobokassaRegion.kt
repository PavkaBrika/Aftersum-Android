package com.breckneck.debtbook.settings.ads

internal fun supportsRobokassa(playBuild: Boolean, playCountry: String?): Boolean =
    !playBuild || playCountry == "RU"
