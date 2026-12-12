package com.breckneck.debtbook.testing

import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.ParcelFileDescriptor

// On API 23 takeScreenshot can return null with an overridden display size.
internal fun UiAutomation.screenBitmap(): Bitmap = takeScreenshot() ?: executeShellCommand("screencap -p").let {
    requireNotNull(ParcelFileDescriptor.AutoCloseInputStream(it).use(BitmapFactory::decodeStream))
}
