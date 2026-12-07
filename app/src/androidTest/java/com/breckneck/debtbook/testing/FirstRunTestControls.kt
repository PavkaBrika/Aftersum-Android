package com.breckneck.debtbook.testing

import android.content.Context
import com.breckneck.debtbook.app.App

internal fun markIntroComplete(context: Context) =
    (context.applicationContext as App).onboarding.skip()

internal fun resetFirstRun(context: Context) =
    (context.applicationContext as App).onboarding.resetForTest()
