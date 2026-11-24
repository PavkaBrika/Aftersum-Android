package com.breckneck.debtbook.settings.ads

import android.app.Activity
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.R
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class RemoveAdsUiState(
    val purchase: RemoveAdsStatus? = null,
    val route: PaymentRoute = PaymentRoute.Unavailable,
    val playOffer: PlayAdsOffer? = null,
    val playState: PurchaseState = PurchaseState.Available,
    val busy: Boolean = false,
    val recoveryCode: String? = null,
    val checkoutCode: String? = null,
    @field:StringRes val message: Int? = null,
)

@HiltViewModel
internal class RemoveAdsViewModel @Inject constructor(
    private val purchase: RemoveAdsPurchase,
    private val play: GooglePlayAdsPurchase,
    private val access: RemoveAdsAccess,
) : ViewModel() {
    val available = access.available
    val canRestoreFromPlay = play.available
    private val _state = MutableStateFlow(RemoveAdsUiState(playState = play.state.value))
    val state = _state.asStateFlow()
    private val _checkout = Channel<String>(Channel.BUFFERED)
    val checkout = _checkout.receiveAsFlow()

    init {
        viewModelScope.launch {
            play.state.collect { state -> _state.update { it.copy(playState = state) } }
        }
    }

    fun refresh() = runPurchaseAction(::refreshPurchaseOptions)

    private suspend fun refreshPurchaseOptions() {
        val cached = purchase.cachedStatus()
        showStatus(cached)
        val route = play.route()
        _state.update { it.copy(route = route, playOffer = null) }
        if (route == PaymentRoute.Robokassa || cached.state in setOf(PurchaseState.Pending, PurchaseState.Owned)) {
            showStatus(purchase.status())
        }
        if (route == PaymentRoute.GooglePlay) {
            play.refresh()
            if (!access.isOwned && play.state.value != PurchaseState.Pending &&
                _state.value.purchase?.state != PurchaseState.Pending
            ) {
                val offer = play.offer()
                _state.update { it.copy(playOffer = offer) }
            }
        } else {
            play.refreshSavedPurchase()
        }
    }

    fun startPlayCheckout(activity: Activity) = runPurchaseAction {
        val offeredPrice = _state.value.playOffer?.price ?: return@runPurchaseAction
        refreshPurchaseOptions()
        val offer = _state.value.playOffer ?: return@runPurchaseAction
        if (offer.price != offeredPrice) {
            _state.update { it.copy(message = R.string.remove_ads_price_changed) }
        } else {
            play.launch(activity, offer)
        }
    }

    fun restoreFromPlay() = runPurchaseAction {
        if (!play.refresh() && play.state.value != PurchaseState.Owned) throw IOException("Play account unavailable")
        if (play.state.value != PurchaseState.Owned && play.state.value != PurchaseState.Pending) {
            _state.update { it.copy(message = R.string.remove_ads_play_restore_not_found) }
        }
    }

    fun showCheckoutCode() = runPurchaseAction {
        val code = purchase.prepareCheckout()
        _state.update { it.copy(checkoutCode = code) }
    }

    fun closeCheckoutCode() {
        _state.update { it.copy(checkoutCode = null) }
    }

    fun startCheckout() {
        closeCheckoutCode()
        runPurchaseAction {
            val previous = _state.value.purchase ?: return@runPurchaseAction
            val route = play.route()
            if (route != PaymentRoute.Robokassa || access.isOwned || play.state.value == PurchaseState.Pending) {
                refreshPurchaseOptions()
                return@runPurchaseAction
            }
            val status = purchase.startCheckout(previous.priceKopecks)
            showStatus(status)
            if (status.priceKopecks != previous.priceKopecks) {
                _state.update { it.copy(message = R.string.remove_ads_price_changed) }
            }
            status.checkoutUrl?.let { _checkout.send(it) }
        }
    }

    fun restore(code: String) = runPurchaseAction {
        val status = purchase.restore(code)
        if (status != null) showStatus(status)
        else _state.update { it.copy(message = R.string.remove_ads_restore_not_found) }
    }

    private suspend fun showStatus(status: RemoveAdsStatus) {
        val code = when (status.state) {
            PurchaseState.Owned, PurchaseState.Pending -> purchase.recoveryCode()
            else -> null
        }
        _state.update { it.copy(purchase = status, recoveryCode = code) }
    }

    private fun runPurchaseAction(action: suspend () -> Unit) {
        if (!available || _state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (_: IOException) {
                _state.update { it.copy(message = R.string.remove_ads_connection_error) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}
