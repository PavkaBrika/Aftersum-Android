package com.breckneck.debtbook.core.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class LedgerState<T>(
    val data: T? = null,
    val subscribed: Boolean = false,
    val failed: Boolean = false,
    val saving: Boolean = false,
    val changeFailed: Boolean = false,
    val revision: Int = 0,
)

/** Refresh on return from the original entry and on access changes. Writes outlive a paused destination. */
internal abstract class LedgerViewModel<T : Any>(private val access: SubscriptionAccess) : ViewModel() {
    private val current = MutableStateFlow(LedgerState<T>())
    val state = current.asStateFlow()
    private var loading: Job? = null

    protected abstract fun read(subscribed: Boolean): T

    suspend fun observe() {
        access.isActive.collect { refresh() }
    }

    fun refresh() {
        val old = current.value
        if (old.saving) return
        loading?.cancel()
        val subscribed = access.isActive.value
        current.value = old.copy(
            data = old.data.takeIf { old.subscribed == subscribed },
            subscribed = subscribed,
            failed = false,
        )
        loading = viewModelScope.launch {
            try {
                val data = withContext(Dispatchers.IO) { read(subscribed) }
                current.value = current.value.copy(data = data, failed = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = current.value.copy(data = null, failed = true)
            }
        }
    }

    fun clearError() {
        current.value = current.value.copy(changeFailed = false)
    }

    protected fun change(block: suspend () -> Unit) {
        val old = current.value
        if (old.saving || old.data == null) return
        loading?.cancel()
        current.value = old.copy(saving = true, changeFailed = false)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
                current.value = old.copy(revision = old.revision + 1, changeFailed = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = old.copy(changeFailed = true)
            }
            refresh()
        }
    }
}
