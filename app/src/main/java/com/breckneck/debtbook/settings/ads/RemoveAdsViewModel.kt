package com.breckneck.debtbook.settings.ads

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.R
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.net.SocketTimeoutException
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class RemoveAdsUiState(
    val purchase: RemoveAdsStatus? = null,
    val canPay: Boolean = false,
    val busy: Boolean = false,
    val awaitingPaymentConfirmation: Boolean = false,
    @field:StringRes val message: Int? = null,
    @field:StringRes val restoreMessage: Int? = null,
)

@HiltViewModel
internal class RemoveAdsViewModel @Inject constructor(
    private val purchase: RemoveAdsPurchase,
    private val paymentAvailability: PaymentAvailability,
    private val analytics: PurchaseAnalytics,
) : ViewModel() {
    val available = purchase.available
    private val _state = MutableStateFlow(RemoveAdsUiState())
    val state = _state.asStateFlow()
    private val _checkout = Channel<CheckoutLink>(Channel.BUFFERED)
    val checkout = _checkout.receiveAsFlow()
    private var dismissedRecoveryCode: String? = null
    private var paymentConfirmationTimeout: Job? = null

    fun refresh() = runPurchaseAction {
        val cached = purchase.cachedStatus()
        showStatus(cached)
        val canPay = paymentAvailability.canPay()
        _state.update { it.copy(canPay = canPay) }
        if (canPay || cached.state == PurchaseState.Pending || cached.state == PurchaseState.Owned) {
            showStatus(purchase.status())
        }
    }

    fun startCheckout(source: PurchaseSource, quotedPriceKopecks: Int? = null) {
        if (!available || _state.value.busy) return
        val current = _state.value.purchase
        val expectedPrice = quotedPriceKopecks ?: current?.priceKopecks ?: return
        val continuing = current?.state == PurchaseState.Pending
        val attempt = CheckoutAttempt(
            source = if (continuing) source.copy(placement = current?.order?.source?.placement) else source,
            continuing = continuing,
        )
        analytics.purchaseClicked(attempt)
        runPurchaseAction(onError = { error ->
            analytics.checkoutError(attempt, CheckoutStage.OrderCreation, when (error) {
                is CheckoutRequestException -> error.category
                is SocketTimeoutException -> CheckoutError.Timeout
                else -> CheckoutError.Network
            })
            _state.update { it.copy(message = R.string.remove_ads_connection_error) }
        }) {
            val canPay = paymentAvailability.canPay()
            _state.update { it.copy(canPay = canPay) }
            if (!canPay) {
                analytics.checkoutError(attempt, CheckoutStage.OrderCreation, CheckoutError.NotAvailable)
                _state.update { it.copy(message = R.string.remove_ads_unavailable) }
                return@runPurchaseAction
            }
            val status = purchase.startCheckout(expectedPrice, source)
            showStatus(status)
            when {
                status.priceKopecks != expectedPrice -> {
                    analytics.checkoutError(attempt, CheckoutStage.OrderCreation, CheckoutError.PriceChanged)
                    _state.update { it.copy(message = R.string.remove_ads_price_changed) }
                }
                status.checkoutUrl != null -> _checkout.send(CheckoutLink(status.checkoutUrl, status.order?.number, attempt))
                status.state != PurchaseState.Owned -> {
                    analytics.checkoutError(attempt, CheckoutStage.OrderCreation, CheckoutError.InvalidResponse)
                    _state.update { it.copy(message = R.string.remove_ads_connection_error) }
                }
            }
        }
    }

    fun openCheckout(link: CheckoutLink, launch: (String) -> Boolean): Boolean {
        val error = try {
            if (launch(link.url)) null else CheckoutError.NoBrowser
        } catch (_: SecurityException) {
            CheckoutError.Blocked
        }
        return if (error == null) {
            analytics.checkoutOpened(link)
            true
        } else {
            analytics.checkoutError(link.attempt, CheckoutStage.Browser, error)
            _state.update { it.copy(message = R.string.remove_ads_connection_error) }
            false
        }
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
        paymentConfirmationTimeout?.cancel()
        val remainingWait = remainingPaymentConfirmationMillis(status.checkoutStartedAtMillis)
        _state.update {
            it.copy(
                purchase = status.copy(
                    showRecoverySheet = status.showRecoverySheet && status.recoveryCode != dismissedRecoveryCode,
                ),
                awaitingPaymentConfirmation = remainingWait > 0,
            )
        }
        paymentConfirmationTimeout = if (remainingWait > 0) {
            viewModelScope.launch {
                delay(remainingWait)
                _state.update { it.copy(awaitingPaymentConfirmation = false) }
            }
        } else {
            null
        }
    }

    private fun runPurchaseAction(
        onError: (IOException) -> Unit = { _state.update { it.copy(message = R.string.remove_ads_connection_error) } },
        action: suspend () -> Unit,
    ) {
        if (!available || _state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (error: IOException) {
                onError(error)
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}
