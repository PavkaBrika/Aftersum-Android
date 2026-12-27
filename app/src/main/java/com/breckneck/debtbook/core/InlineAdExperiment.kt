package com.breckneck.debtbook.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

internal const val INLINE_EXPERIMENT = "inline_format_v1"

// Serialize the first draw across activities. Persist before the first eligible event or SDK request.
internal object InlineAdExperiment {
    @android.annotation.SuppressLint("UseKtx") // The KTX extension discards commit's success flag.
    suspend fun assign(context: Context): AdFormat? = withContext(Dispatchers.IO) {
        context.inlineAdPreview?.let { return@withContext it }
        synchronized(this@InlineAdExperiment) {
            val prefs = context.getSharedPreferences("inline_ad_experiment", Context.MODE_PRIVATE)
            val stored = prefs.getString(INLINE_EXPERIMENT, null)
            choose(stored, save = { value ->
                prefs.edit().putString(INLINE_EXPERIMENT, value).commit()
            })
        }
    }

    internal fun choose(
        stored: String?,
        drawNative: () -> Boolean = { Random.nextBoolean() },
        save: (String) -> Boolean,
    ): AdFormat? = when (stored) {
        "banner" -> AdFormat.InlineBanner
        "native" -> AdFormat.InlineNative
        null -> {
            val format = if (drawNative()) AdFormat.InlineNative else AdFormat.InlineBanner
            format.takeIf { save(it.value) }
        }
        else -> null
    }
}
