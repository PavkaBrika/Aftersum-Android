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
    val canPay: Boolean = false,
    val busy: Boolean = false,
    @field:StringRes val message: Int? = null,
    @field:StringRes val restoreMessage: Int? = null,
)

@HiltViewModel
internal class RemoveAdsViewModel @Inject constructor(
    private val purchase: RemoveAdsPurchase,
    private val paymentAvailability: PaymentAvailability,
) : ViewModel() {
    val available = purchase.available
    private val _state = MutableStateFlow(RemoveAdsUiState())
    val state = _state.asStateFlow()
    private val _checkout = Channel<String>(Channel.BUFFERED)
    val checkout = _checkout.receiveAsFlow()
    private var dismissedRecoveryCode: String? = null

    fun refresh() = runPurchaseAction {
        val cached = purchase.cachedStatus()
        showStatus(cached)
        val canPay = paymentAvailability.canPay()
        _state.update { it.copy(canPay = canPay) }
        if (canPay || cached.state == PurchaseState.Pending || cached.state == PurchaseState.Owned) {
            showStatus(purchase.status())
        }
    }

    fun startCheckout() = runPurchaseAction {
        val previous = _state.value.purchase ?: return@runPurchaseAction
        val canPay = paymentAvailability.canPay()
        _state.update { it.copy(canPay = canPay) }
        if (!canPay) return@runPurchaseAction
        val status = purchase.startCheckout(previous.priceKopecks)
        showStatus(status)
        if (status.priceKopecks != previous.priceKopecks) {
            _state.update { it.copy(message = R.string.remove_ads_price_changed) }
        }
        status.checkoutUrl?.let { _checkout.send(it) }
    }

    fun restore(code: String) = runPurchaseAction(
        onError = { _state.update { it.copy(restoreMessage = R.string.remove_ads_connection_error) } },
    ) {
        clearRestoreMessage()
        val status = purchase.restore(code)
        if (status != null) showStatus(status)
        else _state.update { it.copy(restoreMessage = R.string.remove_ads_restore_not_found) }
    }

    fun clearRestoreMessage() {
        _state.update { it.copy(restoreMessage = null) }
    }

    fun dismissRecoverySheet(code: String) {
        dismissedRecoveryCode = code
        _state.value.purchase?.let(::showStatus)
        viewModelScope.launch {
            try {
                purchase.acknowledgeRecoveryCode(code)
            } catch (_: IOException) {
                // The local confirmation remains available if saving the dismissal fails.
            }
        }
    }

    private fun showStatus(status: RemoveAdsStatus) {
        _state.update {
            it.copy(purchase = status.copy(
                showRecoverySheet = status.showRecoverySheet && status.recoveryCode != dismissedRecoveryCode,
            ))
        }
    }

    private fun runPurchaseAction(
        onError: () -> Unit = { _state.update { it.copy(message = R.string.remove_ads_connection_error) } },
        action: suspend () -> Unit,
    ) {
        if (!available || _state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (_: IOException) {
                onError()
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}
