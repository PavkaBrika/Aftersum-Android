package com.breckneck.debtbook.core

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction

internal enum class InlineAdMode(
    val format: AdFormat?,
    @param:StringRes val label: Int,
    val action: EntryAction,
) {
    Experiment(null, R.string.dev_inline_auto, EntryAction.INLINE_EXPERIMENT),
    Banner(AdFormat.InlineBanner, R.string.dev_inline_banner, EntryAction.INLINE_BANNER),
    Native(AdFormat.InlineNative, R.string.dev_inline_native, EntryAction.INLINE_NATIVE),
}

private const val PREVIEW = "inline_preview"
private val Context.devAds get() = getSharedPreferences("dev_ads", Context.MODE_PRIVATE)

internal var Context.inlineAdMode: InlineAdMode
    get() {
        val value = devAds.getString(PREVIEW, null)
        return InlineAdMode.entries.firstOrNull { it.format?.value == value } ?: InlineAdMode.Experiment
    }
    set(mode) {
        devAds.edit { putString(PREVIEW, mode.format?.value) }
    }

internal val Context.inlineAdPreview: AdFormat? get() = inlineAdMode.format
