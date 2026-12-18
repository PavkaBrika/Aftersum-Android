package com.breckneck.debtbook.settings.plus

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.Plus
import com.breckneck.debtbook.core.planning.PlanAction
import com.breckneck.debtbook.core.planning.PlanEvents
import com.breckneck.debtbook.core.subscription.*
import com.breckneck.debtbook.settings.ads.*
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

internal data class PlusUi(
    val status: PlusStatus? = null,
    val busy: Boolean = false,
    val canPay: Boolean = false,
    val message: Int? = null,
    val restored: Boolean = false,
    val restoreError: Int? = null,
    val code: String? = null,
    val transfer: TransferOptions? = null,
)

internal data class PlusLink(val url: String, val offer: PlusOffer, val number: String, val events: PlanEvents?)

@HiltViewModel
internal class PlusViewModel @Inject constructor(
    private val account: PlusAccount,
    private val availability: PaymentAvailability,
    val analytics: PurchaseAnalytics,
    saved: SavedStateHandle,
) : ViewModel() {
    val place = saved.toRoute<Plus>().place
    private val current = MutableStateFlow(PlusUi(code = account.recoveryCode))
    val state = current.asStateFlow()
    val active = account.isActive
    private val browser = Channel<PlusLink>(Channel.BUFFERED)
    val links = browser.receiveAsFlow()

    private fun accept(status: PlusStatus, canPay: Boolean = current.value.canPay, message: Int? = null) {
        current.value = current.value.copy(status = status, code = account.recoveryCode, canPay = canPay,
            message = message, restoreError = null)
    }

    private fun runOnce(onError: () -> Unit = { message(R.string.plus_network) }, work: suspend () -> Unit) {
        if (current.value.busy) return
        current.value = current.value.copy(busy = true, message = null, restoreError = null)
        viewModelScope.launch {
            try {
                work()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                onError()
            } finally {
                current.value = current.value.copy(busy = false)
            }
        }
    }

    private suspend fun allowed() = try {
        account.configured && availability.canPay()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        false
    }

    fun refresh() = runOnce {
        val canPay = allowed()
        if (!account.configured || !canPay && account.recoveryCode == null) {
            current.value = current.value.copy(canPay = false, message = R.string.plus_unavailable)
        } else {
            accept(account.refresh(), canPay)
        }
    }

    /** Scoped to the visible destination. A pending browser return never opens another tab. */
    suspend fun observe() = coroutineScope {
        refresh()
        // The foreground check and the expiry timer may verify a new period,
        // a refund or a transfer while the account page is still visible.
        launch {
            account.status.filterNotNull().collect { latest ->
                if (!current.value.busy && current.value.status != latest) accept(latest)
            }
        }
        state.map { it.status?.pending?.number }.distinctUntilChanged().collectLatest { pending ->
            if (pending == null) return@collectLatest
            for (seconds in listOf(2, 4, 8, 15, 30, 60)) {
                delay(seconds * 1000L)
                if (current.value.busy) continue
                try {
                    val result = account.refresh()
                    if (!current.value.busy) accept(result)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    if (!current.value.busy) message(R.string.plus_network)
                }
            }
        }
    }

    fun buy(offer: PlusOffer, events: PlanEvents?) {
        val ui = current.value
        val status = ui.status ?: return
        if (!ui.canPay || !status.canBuy || ui.busy || status.prices[offer.plan] != offer.price) return
        if (offer.recurring && !status.recurringAllowed) return
        events?.press(if (status.pending == null) PlanAction.BUY else PlanAction.CONTINUE)
        events?.checkout(offer, null)
        runOnce(onError = {
            events?.checkout(offer, null, "request")
            message(R.string.plus_network)
        }) {
            if (!allowed()) {
                events?.checkout(offer, null, "unavailable")
                current.value = current.value.copy(canPay = false, message = R.string.plus_unavailable)
                return@runOnce
            }
            val result = account.checkout(offer, place.name.lowercase())
            val pending = result.status.pending
            if (pending == null && result.status.active && result.status.problem == null &&
                result.status.lastInvoice != null && result.status.lastInvoice != status.lastInvoice
            ) {
                // A completed order needs no browser, including after a retry.
                accept(result.status)
            } else if (result.checkout == null || pending == null) {
                events?.checkout(offer, null, "offer_changed")
                accept(result.status, message = R.string.plus_changed.takeUnless { result.status.codeReplaced })
            } else {
                accept(result.status)
                browser.send(PlusLink(result.checkout, offer, pending.number, events))
            }
        }
    }

    fun browserResult(link: PlusLink, opened: Boolean) {
        link.events?.checkout(link.offer, link.number, if (opened) null else "browser")
        if (!opened) message(R.string.plus_browser_failed)
    }

    fun cancel(events: PlanEvents?) = runOnce {
        val abandoned = current.value.status?.pending?.automatic == false
        val result = account.cancel()
        if (result.codeReplaced) {
            accept(result)
            return@runOnce
        }
        check(!result.renewing && result.problem != "unknown")
        events?.result(PlanAction.CONFIRM_STOP)
        accept(result, message = when {
            result.pending?.automatic == true -> R.string.plus_already_sent
            abandoned -> R.string.plus_abandoned
            else -> R.string.plus_cancelled
        })
    }

    fun editCode() {
        current.value = current.value.copy(restored = false, restoreError = null, transfer = null)
    }

    fun restore(code: String, events: PlanEvents?, replace: String? = null) = runOnce(onError = {
        current.value = current.value.copy(restoreError = R.string.plus_network)
    }) {
        if (replace != null) analytics.transferAction(TransferAction.Confirm, true, DeviceProduct.PLUS)
        val restored = account.restore(code, replace)
        when {
            restored == null -> current.value = current.value.copy(restoreError = R.string.plus_wrong_code, transfer = null)
            restored.blocked -> {
                accept(restored)
                current.value = current.value.copy(transfer = restored.transfer)
            }
            else -> {
                if (replace != null) analytics.transferCompleted(DeviceProduct.PLUS)
                else events?.result(PlanAction.CONFIRM_RESTORE)
                accept(restored, message = R.string.plus_restored)
                current.value = current.value.copy(restored = true)
            }
        }
    }

    fun message(id: Int) { current.value = current.value.copy(message = id) }
}
