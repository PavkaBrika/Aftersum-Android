package com.breckneck.debtbook.debt.allocation

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.navigation.AllocateRepayment
import com.breckneck.debtbook.debt.details.RecordLoanPayment
import com.breckneck.deptbook.domain.model.AllocationResult
import com.breckneck.deptbook.domain.model.Receivables
import com.breckneck.deptbook.domain.model.RepaymentAllocation
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.DebtRepository
import com.breckneck.deptbook.domain.repository.HumanRepository
import com.breckneck.deptbook.domain.util.DecimalInput
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class AllocationDraft(
    val total: String = "",
    val selected: Map<Int, String> = emptyMap(),
    val requestId: String = UUID.randomUUID().toString(),
) {
    fun preview(book: Receivables): AllocationPreview {
        val amount = DecimalInput.parse(total, book.currency)?.takeIf { it.signum() > 0 }
        val values = selected.mapValues { (id, text) ->
            DecimalInput.parse(text, book.currency, book.byId[id]?.remaining)?.takeIf { it.signum() > 0 }
        }
        val valid = values.all { (id, value) -> value != null && book.byId[id]?.let { value <= it.remaining } == true }
        val assigned = values.values.filterNotNull().sumOf { it }
        return AllocationPreview(amount, values, valid, amount?.minus(assigned), book.outstanding - assigned)
    }
}

internal data class AllocationPreview(
    val total: BigDecimal?,
    val parts: Map<Int, BigDecimal?>,
    val withinBalances: Boolean,
    val difference: BigDecimal?,
    val outstanding: BigDecimal,
) {
    val matches = parts.isNotEmpty() && withinBalances && difference?.signum() == 0
}

internal data class AllocationState(
    val book: Receivables? = null,
    val draft: AllocationDraft = AllocationDraft(),
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val changed: Boolean = false,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
    val result: AllocationResult? = null,
) {
    val enabled get() = !loading && !saving && !loadFailed && result == null && (book?.loans?.size ?: 0) >= 2
}

@HiltViewModel
internal class AllocationViewModel @Inject constructor(
    private val handle: SavedStateHandle,
    private val humans: HumanRepository,
    private val debts: DebtRepository,
    private val transaction: DataTransaction,
    private val payments: RecordLoanPayment,
) : ViewModel() {
    private val humanId = handle.toRoute<AllocateRepayment>().humanId
    private val mutable = MutableStateFlow(AllocationState())
    val state = mutable.asStateFlow()
    private var reading = false

    fun refresh() {
        if (reading || state.value.saving || state.value.result != null) return
        reading = true
        mutable.value = state.value.copy(loading = true, loadFailed = false)
        viewModelScope.launch {
            try {
                val (book, key) = withContext(Dispatchers.IO) {
                    val current = transaction.run {
                        Receivables.from(humans.getHuman(humanId), debts.getAllDebtsById(humanId))
                    }
                    current to current?.let(::fingerprint)
                }
                val last = handle.get<ByteArray>("snapshot")
                val changed = last != null && !last.contentEquals(key)
                val draft = if (changed) {
                    // A different person or currency must never inherit even the total.
                    AllocationDraft(total = handle.get<String>("total").orEmpty().takeIf {
                        book?.currency == handle.get<String>("currency") && book?.name == handle.get<String>("owner")
                    }.orEmpty())
                } else {
                    val amounts = handle.get<Bundle>("amounts") ?: Bundle()
                    AllocationDraft(handle.get<String>("total").orEmpty(),
                        amounts.keySet().associate { it.toInt() to amounts.getString(it).orEmpty() },
                        handle.get<String>("request") ?: UUID.randomUUID().toString())
                }
                handle["snapshot"] = key
                handle["currency"] = book?.currency
                handle["owner"] = book?.name
                remember(draft)
                mutable.value = AllocationState(book, draft, loading = false, changed = changed || state.value.changed)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutable.value = state.value.copy(loading = false, loadFailed = true)
            } finally {
                reading = false
            }
        }
    }

    // Keep a small snapshot marker across process death, never a copy of the ledger.
    private fun fingerprint(book: Receivables): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(book.toString().toByteArray())

    private fun remember(draft: AllocationDraft) {
        handle["total"] = draft.total
        handle["request"] = draft.requestId
        handle["amounts"] = Bundle().apply { draft.selected.forEach { (id, text) -> putString(id.toString(), text) } }
    }

    private fun edit(draft: AllocationDraft) {
        val current = state.value
        if (!current.enabled || current.draft == draft) return
        remember(draft)
        mutable.value = current.copy(draft = draft, saveFailed = false, changed = false)
    }

    fun total(text: String) = edit(state.value.draft.copy(total = text))

    fun part(id: Int, text: String?) {
        val draft = state.value.draft
        edit(draft.copy(selected = if (text == null) draft.selected - id else draft.selected + (id to text)))
    }

    fun save() {
        val current = state.value
        val book = current.book ?: return
        if (!current.enabled) return
        val preview = current.draft.preview(book)
        if (!preview.matches) return
        val request = RepaymentAllocation(book, requireNotNull(preview.total),
            preview.parts.mapValues { requireNotNull(it.value) }, current.draft.requestId)
        mutable.value = current.copy(saving = true, saveFailed = false)
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { payments.allocate(request) }
                if (result == AllocationResult.CHANGED) {
                    mutable.value = current.copy(changed = true)
                    refresh()
                } else {
                    mutable.value = current.copy(result = result)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutable.value = current.copy(saveFailed = true)
            }
        }
    }
}
