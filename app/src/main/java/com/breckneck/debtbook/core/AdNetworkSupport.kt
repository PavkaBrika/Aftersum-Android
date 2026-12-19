package com.breckneck.debtbook.core

import android.content.Context
import android.os.Build
import android.webkit.WebSettings

/** Device limits affect Yandex formats only. The purchase and in-app promotion remain available. */
internal data class AdNetworkSupport(val banners: Boolean, val fullscreen: Boolean) {
    companion object {
        fun detect(context: Context): AdNetworkSupport =
            evaluate(Build.VERSION.SDK_INT, Runtime.getRuntime().maxMemory()) {
                // Use the active renderer. Never store or report its user agent.
                WebSettings.getDefaultUserAgent(context)
            }

        fun evaluate(sdk: Int, maxHeap: Long, userAgent: () -> String): AdNetworkSupport {
            // Stock Android 6 WebView 44 reports impressions for blank rectangles.
            val banners = sdk != Build.VERSION_CODES.M || try {
                !userAgent().contains("Chrome/44.")
            } catch (_: RuntimeException) {
                false
            }
            // The SDK allocates transition bitmaps asynchronously. On a 48 MiB app
            // heap this can crash after onAdShown, outside the call to show().
            return AdNetworkSupport(banners, fullscreen = maxHeap > 48L * 1024 * 1024)
        }
    }
}
