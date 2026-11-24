package com.breckneck.debtbook.settings.ads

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
    val busy: Boolean = false,
    val recoveryCode: String? = null,
    val checkoutCode: String? = null,
    @field:StringRes val message: Int? = null,
)

@HiltViewModel
internal class RemoveAdsViewModel @Inject constructor(private val purchase: RemoveAdsPurchase) : ViewModel() {
    val available = purchase.available
    private val _state = MutableStateFlow(RemoveAdsUiState())
    val state = _state.asStateFlow()
    private val _checkout = Channel<String>(Channel.BUFFERED)
    val checkout = _checkout.receiveAsFlow()

    fun refresh() = runPurchaseAction {
        if (_state.value.purchase == null) showStatus(purchase.cachedStatus())
        showStatus(purchase.status())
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
