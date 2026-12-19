package com.breckneck.debtbook.core

import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.common.AdTheme

internal fun yandexAdRequest(adUnitId: String, darkTheme: Boolean): AdRequest =
    AdRequest.Builder(adUnitId)
        .setPreferredTheme(if (darkTheme) AdTheme.DARK else AdTheme.LIGHT)
        .build()
