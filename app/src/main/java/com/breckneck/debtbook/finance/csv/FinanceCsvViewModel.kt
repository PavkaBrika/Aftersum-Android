package com.breckneck.debtbook.finance.csv

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.navigation.FinanceCsvPreview
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import javax.inject.Inject

internal sealed interface CsvImportState {
    data object Loading : CsvImportState
    data object ReadFailed : CsvImportState
    data class Review(
        val preview: CsvPreview,
        val choices: Map<CsvCategory, Int> = emptyMap(),
        val saving: Boolean = false,
        val saveFailed: Boolean = false,
        val reviewChanged: Boolean = false,
    ) : CsvImportState
    data class Saved(val periods: List<CsvImportedPeriod>) : CsvImportState
}

@HiltViewModel
internal class FinanceCsvViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val importer: FinanceCsvImport,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val resolver = context.contentResolver
    private val current = MutableStateFlow<CsvImportState>(
        savedState.get<ArrayList<CsvImportedPeriod>>("periods")?.let(CsvImportState::Saved)
            ?: savedState.get<CsvImportedPeriod>("period")?.let { CsvImportState.Saved(listOf(it)) }
            ?: CsvImportState.Loading
    )
    val state = current.asStateFlow()

    init {
        if (current.value == CsvImportState.Loading) {
            val uri = savedState.get<String>("selectedFileUri") ?: savedState.toRoute<FinanceCsvPreview>().uri
            load(Uri.parse(uri))
        }
    }

    fun open(uri: Uri) {
        if (current.value == CsvImportState.Loading || (current.value as? CsvImportState.Review)?.saving == true) return
        savedState["selectedFileUri"] = uri.toString()
        current.value = CsvImportState.Loading
        load(uri)
    }

    private fun load(uri: Uri) {
        viewModelScope.launch {
            try {
                val preview = withContext(Dispatchers.IO) {
                    val filename = displayName(uri)
                    val csv = requireNotNull(resolver.openInputStream(uri)).use { stream ->
                        val bytes = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = stream.read(buffer)
                            if (count == -1) break
                            if (bytes.size() + count > CSV_MAX_BYTES) {
                                return@use FinanceCsv(emptyList(), listOf(CsvError(null, CsvProblem.TOO_LARGE)))
                            }
                            bytes.write(buffer, 0, count)
                        }
                        val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
                        parseFinanceCsv(text).copy(fingerprint = com.breckneck.deptbook.domain.bank.bankKey("csv", text))
                    }
                    importer.preview(filename, csv)
                }
                current.value = CsvImportState.Review(preview)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = CsvImportState.ReadFailed
            }
        }
    }

    private fun displayName(uri: Uri): String {
        if (uri.scheme == ContentResolver.SCHEME_FILE) return uri.lastPathSegment ?: "CSV"
        return resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "CSV"
    }

    fun choose(category: CsvCategory, id: Int) {
        val review = current.value as? CsvImportState.Review ?: return
        if (!review.saving) current.value = review.copy(choices = review.choices + (category to id))
    }

    fun add(repeat: Boolean = false) {
        val review = current.value as? CsvImportState.Review ?: return
        if (review.saving || !review.preview.canAdd(review.choices)) return
        val repeatId = if (repeat) java.util.UUID.randomUUID().toString() else null
        current.value = review.copy(saving = true, saveFailed = false)
        viewModelScope.launch {
            try {
                val commit = database.BankWriteGuard.mutex.withLock {
                    withContext(Dispatchers.IO) { importer.add(review.preview, review.choices, repeatId) }
                }
                current.value = when (val result = commit) {
                    is CsvCommit.Saved -> {
                        savedState["periods"] = ArrayList(result.periods)
                        CsvImportState.Saved(result.periods)
                    }
                    is CsvCommit.Changed -> CsvImportState.Review(
                        result.preview,
                        review.choices.filter { (key, id) ->
                            result.preview.categories[key].orEmpty().any { it.category.id == id }
                        },
                        reviewChanged = true,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = review.copy(saveFailed = true)
            }
        }
    }
}
