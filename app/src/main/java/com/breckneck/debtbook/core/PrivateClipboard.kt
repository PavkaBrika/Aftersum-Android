package com.breckneck.debtbook.core

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.annotation.StringRes

/** Keep recovery keys and financial amounts out of the system clipboard preview. */
internal fun Context.copySensitiveText(@StringRes label: Int, text: String, @StringRes copied: Int) {
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(getString(label), text)
    if (Build.VERSION.SDK_INT >= 24) {
        val sensitive = if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE
            else "android.content.extra.IS_SENSITIVE"
        clip.description.extras = PersistableBundle().apply { putBoolean(sensitive, true) }
    }
    clipboard.setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, copied, Toast.LENGTH_SHORT).show()
}
