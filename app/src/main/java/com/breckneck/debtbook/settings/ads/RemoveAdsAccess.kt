package com.breckneck.debtbook.settings.ads

import javax.inject.Inject
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

internal class RemoveAdsAccess @Inject constructor(
    private val robokassa: RemoveAdsPurchase,
    private val play: GooglePlayAdsPurchase,
) {
    val available get() = robokassa.available
    val isOwned get() = robokassa.owned.value || play.state.value == PurchaseState.Owned
    val ownershipChanges = combine(robokassa.owned, play.state) { roboOwned, playState ->
        roboOwned || playState == PurchaseState.Owned
    }

    suspend fun refreshSavedPurchases() = coroutineScope {
        launch { robokassa.refreshSavedPurchase() }
        launch { play.refreshSavedPurchase() }
    }
}
