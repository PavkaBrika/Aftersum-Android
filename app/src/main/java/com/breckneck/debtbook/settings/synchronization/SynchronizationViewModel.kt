package com.breckneck.debtbook.settings.synchronization

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.core.onboarding.FirstRunState
import com.breckneck.debtbook.settings.synchronization.util.BackupDrive
import com.breckneck.deptbook.domain.usecase.AppData.GetAllAppData
import com.breckneck.deptbook.domain.usecase.AppData.ReplaceAllAppData
import com.breckneck.deptbook.domain.usecase.Settings.GetIsAuthorized
import com.breckneck.deptbook.domain.usecase.Settings.SetIsAuthorized
import com.breckneck.deptbook.domain.usecase.Settings.SetUserData
import com.google.android.gms.tasks.Task
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import com.breckneck.debtbook.R
import dagger.hilt.android.qualifiers.ApplicationContext
import com.breckneck.deptbook.domain.backup.BackupCodec
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class LocalRestoreFailure(@StringRes val messageRes: Int, cause: Exception) : Exception(cause)

@HiltViewModel
class SynchronizationViewModel @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val getFinanceCurrency: com.breckneck.deptbook.domain.usecase.Settings.GetFinanceCurrency,
    private val getIsAuthorized: GetIsAuthorized,
    private val setIsAuthorized: SetIsAuthorized,
    private val getAllAppData: GetAllAppData,
    private val replaceAllAppData: ReplaceAllAppData,
    private val setUserData: SetUserData,
    savedStateHandle: SavedStateHandle,
    firstRun: FirstRunState,
) : ViewModel() {

    private val backupFiles = BackupFiles(context)
    private val backupTransfer = BackupTransfer(
        readCurrentData = getAllAppData::execute,
        replaceCurrentData = replaceAllAppData::execute,
        retainPrevious = backupFiles::retainPrevious,
        photos = backupFiles,
        legacyFinanceCurrency = getFinanceCurrency::execute,
        firstEntries = firstRun::history,
        mergeRestoredEntries = firstRun::mergeRestored,
    )
    enum class RestoreSource { FILE, DRIVE_LATEST, DRIVE_PREVIOUS, BEFORE_RESTORE }
    internal enum class SaveDestination { DRIVE, FILE }
    enum class CompletedOperation { FILE_SAVED, DRIVE_SAVED, RESTORED }
    class RestorePreview(
        val createdAt: Long?,
        val operationCount: Int,
        val debtCount: Int,
        val goalCount: Int,
        val photoCount: Int,
        val legacy: Boolean,
        val legacyFinanceCurrency: String,
        val source: RestoreSource,
        val fileName: String? = null,
    )
    data class DriveBackup(val source: RestoreSource, val content: String?, val preview: RestorePreview?)
    private var driveLoadJob: Job? = null
    val driveBackups = MutableLiveData<List<DriveBackup>?>(null)
    val driveReady = MutableLiveData(false)
    val driveConnectionFailed = MutableLiveData(false)
    private val _driveSignInPending = savedStateHandle.getLiveData("driveSignInPending", false)
    internal val driveSignInPending: LiveData<Boolean> = _driveSignInPending
    private var pendingRestore: String? = null
    val restorePreview = MutableLiveData<RestorePreview?>(null)
    val hasPrevious = MutableLiveData(backupFiles.hasPrevious())
    val operationSucceeded = MutableLiveData<CompletedOperation?>(null)
    private val _operationError = MutableLiveData<Exception?>(null)
    val operationError: LiveData<Exception?> = _operationError

    private val _isAuthorized = MutableLiveData<Boolean>()
    val isAuthorized: LiveData<Boolean>
        get() = _isAuthorized
    private val _userName = MutableLiveData<String>()
    val userName: LiveData<String>
        get() = _userName
    private val _emailAddress = MutableLiveData<String>()
    val emailAddress: LiveData<String>
        get() = _emailAddress
    private var _driveServiceHelper = MutableLiveData<BackupDrive?>()
    val driveServiceHelper: LiveData<BackupDrive?>
        get() = _driveServiceHelper
    private val _savingTo = MutableLiveData<SaveDestination?>(null)
    internal val savingTo: LiveData<SaveDestination?>
        get() = _savingTo
    private val _isRestoring = MutableLiveData<Boolean>(false)
    val isRestoring: LiveData<Boolean>
        get() = _isRestoring
    private val _comparison = MutableLiveData<DriveComparison?>(null)
    internal val comparison: LiveData<DriveComparison?> get() = _comparison
    private var comparisonJob: Job? = null

    init {
        getIsAuthorized()
    }

    internal fun clearComparison() {
        comparisonJob?.cancel()
        comparisonJob = null
        _comparison.value = null
    }

    /** Read the latest file again. The previous version is never a fallback for comparison. */
    internal fun compareDrive(onChecked: () -> Unit) {
        if (busy() || driveReady.value != true || isAuthorized.value != true) return
        val helper = driveServiceHelper.value ?: return
        _operationError.value = null
        _comparison.value = DriveComparison.Reading
        comparisonJob = viewModelScope.launch {
            val result = try {
                val id = helper.queryFiles(BACKUP_FILE_NAME).awaitCompletion().files.firstOrNull()?.id
                if (id == null) DriveComparison.Missing else {
                    val (name, content) = helper.readFile(id).awaitCompletion()
                    if (name == BACKUP_FILE_NAME) backupTransfer.compare(content) else DriveComparison.Unavailable
                }
            } catch (cancelled: CancellationException) {
                if (kotlinx.coroutines.currentCoroutineContext().isActive) DriveComparison.Unavailable
                else throw cancelled
            } catch (_: BackupSizeLimitExceededException) {
                DriveComparison.Unreadable
            } catch (authorization: UserRecoverableAuthIOException) {
                _operationError.value = authorization
                DriveComparison.Unavailable
            } catch (_: Exception) {
                DriveComparison.Unavailable
            }
            if (helper !== driveServiceHelper.value) return@launch
            _comparison.value = result
            if (result is DriveComparison.Checked) onChecked()
        }
    }

    private fun getIsAuthorized() {
        _isAuthorized.value = getIsAuthorized.execute()
    }

    fun setIsAuthorized(isAuthorized: Boolean) {
        if (!isAuthorized) {
            clearComparison()
            // Downloaded copies belong to the open restore flow and survive reconnection.
            driveConnectionFailed.value = false
            driveReady.value = false
            _driveServiceHelper.value = null
        }
        _isAuthorized.value = isAuthorized
        setIsAuthorized.execute(isAuthorized)
    }

    fun setUser(name: String?, email: String?) {
        if (_emailAddress.value != email) clearComparison()
        _userName.value = name.orEmpty()
        _emailAddress.value = email.orEmpty()
        setUserData.execute(name.orEmpty(), email.orEmpty())
    }

    fun uploadBackup() {
        if (busy() || driveReady.value != true) return
        val helper = driveServiceHelper.value ?: return
        clearComparison()
        _savingTo.value = SaveDestination.DRIVE
        _operationError.value = null
        viewModelScope.launch {
            try {
                backupTransfer.upload { content ->
                    val existingId = helper.queryFiles(BACKUP_FILE_NAME).awaitCompletion().files.firstOrNull()?.id
                    val old = existingId?.let { helper.readFile(it).awaitCompletion().second }.orEmpty()
                    if (old.isNotBlank()) {
                        withContext(Dispatchers.IO) { BackupCodec().decode(old) }
                        val previousId = helper.queryFiles(PREVIOUS_FILE_NAME).awaitCompletion().files.firstOrNull()?.id
                            ?: helper.createFile(PREVIOUS_FILE_NAME).awaitCompletion()
                        helper.saveFile(previousId, PREVIOUS_FILE_NAME, old).awaitCompletion()
                    }
                    val id = existingId ?: helper.createFile(BACKUP_FILE_NAME).awaitCompletion()
                    helper.saveFile(id, BACKUP_FILE_NAME, content).awaitCompletion()
                }
                operationSucceeded.value = CompletedOperation.DRIVE_SAVED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _operationError.value = error
            } finally {
                _savingTo.value = null
            }
        }
    }

    private fun transferring() = savingTo.value != null || isRestoring.value == true
    val blocksExit: Boolean get() = transferring() && driveBackups.value == null

    private fun busy() = transferring() || restorePreview.value != null || driveBackups.value != null ||
        _comparison.value == DriveComparison.Reading

    /** Read-only listing. Opening this sheet never replaces local records or a Drive file. */
    fun loadDriveBackups() {
        if (busy() || driveReady.value != true) return
        val helper = driveServiceHelper.value ?: return
        _isRestoring.value = true
        driveBackups.value = emptyList()
        _operationError.value = null
        driveLoadJob = viewModelScope.launch {
            try {
                val copies = mutableListOf<DriveBackup>()
                for ((name, source) in listOf(BACKUP_FILE_NAME to RestoreSource.DRIVE_LATEST,
                    PREVIOUS_FILE_NAME to RestoreSource.DRIVE_PREVIOUS)) {
                    val id = helper.queryFiles(name).awaitCompletion().files.firstOrNull()?.id ?: continue
                    val content = helper.readFile(id).awaitCompletion().second
                    // A sign-in in older versions may have created an empty placeholder.
                    if (content.isBlank()) continue
                    val preview = try { preview(content, source) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { null }
                    copies += DriveBackup(source, content.takeIf { preview != null }, preview)
                }
                driveBackups.value = copies
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                dismissDriveBackups()
                _operationError.value = error
            } finally { _isRestoring.value = false }
        }
    }

    fun dismissDriveBackups() { driveLoadJob?.cancel(); driveBackups.value = null }

    fun chooseDriveBackup(backup: DriveBackup) {
        if (transferring() || driveBackups.value?.contains(backup) != true || backup.content == null) return
        // The list already validated these bytes. Keep it for back navigation, without another read.
        if (restorePreview.value != null) return
        pendingRestore = backup.content
        restorePreview.value = backup.preview
    }

    fun restoreFile(uri: Uri) = prepareRestore(RestoreSource.FILE, uri) {
        withContext(Dispatchers.IO) {
            requireNotNull(context.contentResolver.openInputStream(uri)).bufferedReader(Charsets.UTF_8).use {
                it.readTextBounded(BackupCodec.MAX_CHARACTERS)
            }
        }
    }

    fun restorePreviousLocalBackup() = prepareRestore(RestoreSource.BEFORE_RESTORE) {
        withContext(Dispatchers.IO) { backupFiles.readPrevious() }
    }

    private suspend fun preview(content: String, source: RestoreSource, fileName: String? = null): RestorePreview {
        val document = backupTransfer.preview(content)
        return RestorePreview(
            createdAt = document.createdAt,
            operationCount = document.data.financeList.size,
            debtCount = document.data.debtList.count { it.repaymentOfId == null },
            goalCount = document.data.goalList.size,
            photoCount = document.photos.size,
            legacy = document.legacy,
            legacyFinanceCurrency = getFinanceCurrency.execute(),
            source = source,
            fileName = fileName,
        )
    }

    private fun prepareRestore(source: RestoreSource, uri: Uri? = null, read: suspend () -> String) {
        if (busy()) return
        _isRestoring.value = true
        _operationError.value = null
        viewModelScope.launch {
            var fileRead = false
            try {
                val content = read()
                fileRead = true
                val name = uri?.let { withContext(Dispatchers.IO) {
                    if (it.scheme == "file") it.lastPathSegment else
                        runCatching {
                            context.contentResolver.query(it, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                                if (cursor.moveToFirst()) cursor.getString(0) else null
                            }
                        }.getOrNull()
                } }
                val document = preview(content, source, name)
                pendingRestore = content
                restorePreview.value = document
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _operationError.value = when {
                    source != RestoreSource.FILE -> error
                    fileRead || error is BackupSizeLimitExceededException ->
                        LocalRestoreFailure(R.string.backup_file_invalid, error)
                    else -> LocalRestoreFailure(R.string.backup_file_read_failed, error)
                }
            }
            finally { _isRestoring.value = false }
        }
    }

    fun dismissRestorePreview() { pendingRestore = null; restorePreview.value = null }

    fun backFromRestore() {
        if (restorePreview.value != null) dismissRestorePreview() else dismissDriveBackups()
    }

    fun confirmRestore() {
        if (transferring()) return
        val content = pendingRestore ?: return
        clearComparison()
        dismissDriveBackups()
        dismissRestorePreview()
        _isRestoring.value = true
        _operationError.value = null
        viewModelScope.launch {
            try {
                backupTransfer.restore { content }
                hasPrevious.value = backupFiles.hasPrevious()
                operationSucceeded.value = CompletedOperation.RESTORED
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { _operationError.value = error }
            finally { _isRestoring.value = false }
        }
    }

    fun exportFile(uri: Uri) {
        if (busy()) return
        clearComparison()
        _savingTo.value = SaveDestination.FILE
        _operationError.value = null
        viewModelScope.launch {
            try {
                backupTransfer.upload { content ->
                    withContext(Dispatchers.IO) {
                        requireNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                            .bufferedWriter(Charsets.UTF_8).use { it.write(content) }
                    }
                }
                operationSucceeded.value = CompletedOperation.FILE_SAVED
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { _operationError.value = error }
            finally { _savingTo.value = null }
        }
    }

    internal fun startDriveSignIn(): Boolean {
        if (_driveSignInPending.value == true) return false
        _operationError.value = null
        _driveSignInPending.value = true
        return true
    }

    internal fun finishDriveSignIn() {
        _driveSignInPending.value = false
    }

    fun dismissOperationError() {
        _operationError.value = null
    }

    fun driveConnected() {
        driveConnectionFailed.value = false
        driveReady.value = true
    }

    fun setDriveServiceHelper(helper: BackupDrive) {
        clearComparison()
        _operationError.value = null
        driveReady.value = false
        driveConnectionFailed.value = false
        _driveServiceHelper.value = helper
    }

    fun failDriveConnection(error: Exception) {
        clearComparison()
        driveConnectionFailed.value = true
        _operationError.value = error
    }

    companion object {
        const val BACKUP_FILE_NAME = "DebtBookSync.json"
        const val PREVIOUS_FILE_NAME = "DebtBookBackup.previous.json"
    }
}

private suspend fun <T> Task<T>.awaitCompletion(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener(Executor { it.run() }) { task ->
        if (!continuation.isActive) return@addOnCompleteListener
        when {
            task.isCanceled -> continuation.cancel()
            task.isSuccessful -> continuation.resume(task.result)
            else -> continuation.resumeWithException(task.exception ?: IllegalStateException("Drive operation failed"))
        }
    }
}
