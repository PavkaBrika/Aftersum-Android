package com.breckneck.debtbook.reminders

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

internal fun ComposeTestRule.offerCapture(name: String) {
    if (InstrumentationRegistry.getArguments().getString("offerFrames") != "1") return
    mainClock.advanceTimeBy(700)
    waitForIdle()
    val inst = InstrumentationRegistry.getInstrumentation()
    val bitmap = inst.uiAutomation.takeScreenshot() ?: return
    File(inst.targetContext.getExternalFilesDir(null), "$name.png").outputStream().use {
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
    }
    bitmap.recycle()
}
