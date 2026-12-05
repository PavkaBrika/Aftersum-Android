package com.breckneck.debtbook.settings.ads

import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.GetBillingConfigParams
import com.android.billingclient.api.PendingPurchasesParams
import com.breckneck.debtbook.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

internal class PaymentAvailability @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    suspend fun canPay(): Boolean {
        if (BuildConfig.DEBUG) return true
        val client = BillingClient.newBuilder(context)
            .setListener { _, _ -> }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()
        val countryResult = CompletableDeferred<String?>()
        val country = try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (!countryResult.isActive) return
                    if (result.responseCode != BillingResponseCode.OK) {
                        countryResult.complete(null)
                        return
                    }
                    client.getBillingConfigAsync(GetBillingConfigParams.newBuilder().build()) { response, config ->
                        countryResult.complete(config?.countryCode.takeIf { response.responseCode == BillingResponseCode.OK })
                    }
                }

                override fun onBillingServiceDisconnected() {
                    countryResult.complete(null)
                }
            })
            withTimeoutOrNull(8_000) { countryResult.await() }
        } finally {
            countryResult.cancel()
            client.endConnection()
        }
        return supportsRobokassa(playBuild = true, playCountry = country)
    }
}
