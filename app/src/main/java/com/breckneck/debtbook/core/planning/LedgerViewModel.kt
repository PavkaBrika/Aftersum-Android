package com.breckneck.debtbook.core.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class LedgerState<T>(
    val data: T? = null,
    val unrestricted: Boolean = false,
    val failed: Boolean = false,
    val saving: Boolean = false,
    val changeFailed: Boolean = false,
    val revision: Int = 0,
)

/** Refresh on return from the original entry and on access changes. Writes outlive a paused destination. */
internal abstract class LedgerViewModel<T : Any>(
    private val access: PlanningAccess,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val current = MutableStateFlow(LedgerState<T>())
    val state = current.asStateFlow()
    private var loading: Job? = null

    protected abstract fun read(unrestricted: Boolean): T

    suspend fun observe() {
        access.unrestricted.collect { refresh() }
    }

    fun refresh() {
        val old = current.value
        val unrestricted = access.unrestricted.value
        current.value = old.copy(
            data = old.data.takeIf { old.unrestricted == unrestricted },
            unrestricted = unrestricted,
            failed = false,
        )
        if (old.saving) return // The writer reloads before it enables actions again.
        loading?.cancel()
        loading = viewModelScope.launch { reload(old.revision) }
    }

    private suspend fun reload(revision: Int, changeFailed: Boolean? = null) {
        while (true) {
            val unrestricted = access.unrestricted.value
            val data = try {
                withContext(io) { read(unrestricted) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            // A write can outlive the destination's access collector.
            if (unrestricted != access.unrestricted.value) continue
            current.value = LedgerState(
                data = data, unrestricted = unrestricted, failed = data == null,
                changeFailed = changeFailed ?: current.value.changeFailed, revision = revision,
            )
            return
        }
    }

    fun clearError() {
        current.value = current.value.copy(changeFailed = false)
    }

    protected fun change(result: SavedPlan? = null, block: suspend () -> Unit) {
        val old = current.value
        if (old.saving || old.data == null) return
        loading?.cancel()
        current.value = old.copy(saving = true, changeFailed = false)
        viewModelScope.launch {
            val saved = try {
                withContext(io) { block() }
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (saved && result != null) PlanEvents.saved(result)
            // A failed re-read must not turn a committed contribution into a retryable write.
            reload(if (saved) old.revision + 1 else old.revision, changeFailed = !saved)
        }
    }
}
