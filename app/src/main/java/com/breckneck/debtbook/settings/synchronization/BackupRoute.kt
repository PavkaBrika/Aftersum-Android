package com.breckneck.debtbook.settings.synchronization

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.auth.SystemPicker
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.openSettingsIntent
import com.breckneck.debtbook.settings.synchronization.util.DriveServiceHelper
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.api.client.extensions.android.http.AndroidHttp
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun BackupRoute(
    vm: SynchronizationViewModel,
    insets: PaddingValues,
    activity: MainActivity,
    onBack: () -> Unit,
) {
    val colors = bubbleColors()
    val failure by vm.operationError.observeAsState()
    BackupActivityIntegration(vm, activity, reconnectOnEntry = true) { actions ->
        Surface(color = colors.background, contentColor = colors.ink) {
            BackupScreen(
                vm, insets, actions.driveAvailable, actions.snackbar,
                onBack = { if (!vm.blocksExit) onBack() },
                onExport = actions.exportFile,
                onImport = actions.importFile,
                onSignIn = actions.signIn,
                onReconnect = actions.reconnect,
                onSignOut = {
                    GoogleSignIn.getClient(activity, GoogleSignInOptions.DEFAULT_SIGN_IN).signOut()
                        .addOnSuccessListener { vm.setIsAuthorized(false) }
                        .addOnFailureListener(vm::failDriveConnection)
                },
                onPrivacy = {
                    activity.openSettingsIntent(Intent(Intent.ACTION_VIEW, activity.getString(R.string.privacy_policy_url).toUri())) {
                        actions.feedback.show(R.string.settings_no_handler)
                    }
                },
            )
        }

        val error = failure
        if (LocalRouteActive.current && error != null && error !is UserRecoverableAuthIOException) {
            val message = (error as? LocalRestoreFailure)?.messageRes ?: R.string.backup_transfer_failed
            AlertDialog(
                onDismissRequest = vm::dismissOperationError,
                containerColor = colors.paper,
                titleContentColor = colors.ink,
                textContentColor = colors.ink,
                title = { Text(stringResource(R.string.error)) },
                text = { Text(stringResource(message), Modifier.verticalScroll(rememberScrollState())) },
                confirmButton = {
                    TextButton(onClick = vm::dismissOperationError) {
                        Text(stringResource(R.string.notice_got_it))
                    }
                },
            )
        }
    }
}

internal class BackupActivityActions(
    val driveAvailable: Boolean,
    val snackbar: SnackbarHostState,
    val feedback: BackupFeedback,
    val pickingFile: Boolean,
    val exportFile: () -> Unit,
    val importFile: () -> Unit,
    val signIn: () -> Unit,
    val reconnect: () -> Unit,
)

@Composable
internal fun BackupActivityIntegration(
    vm: SynchronizationViewModel,
    activity: MainActivity,
    reconnectOnEntry: Boolean = false,
    onRestored: (() -> Unit)? = null,
    onSignInCancelled: () -> Unit = {},
    canRequestDriveAuthorization: () -> Boolean = { true },
    onDriveAuthorizationResult: (Boolean) -> Unit = {},
    content: @Composable (BackupActivityActions) -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val feedback = remember { BackupFeedback(activity, snackbar, scope) }
    val driveAvailable = remember(activity) {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(activity) == ConnectionResult.SUCCESS
    }
    val export = rememberBackupDocumentPicker(
        activity, SystemPicker.BACKUP_EXPORT, ActivityResultContracts.CreateDocument("application/json"),
        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        onFailure = { feedback.show(R.string.settings_no_handler) },
    ) { uri -> uri?.let(vm::exportFile) }
    var pickingFile by rememberSaveable { mutableStateOf(false) }
    val import = rememberBackupDocumentPicker(
        activity, SystemPicker.BACKUP_IMPORT, ActivityResultContracts.OpenDocument(),
        Intent.FLAG_GRANT_READ_URI_PERMISSION,
        onFailure = {
            pickingFile = false
            feedback.show(R.string.settings_no_handler)
        },
    ) { uri ->
        pickingFile = false
        uri?.let(vm::restoreFile)
    }
    fun importFile() {
        if (pickingFile) return
        pickingFile = true
        import(arrayOf("application/json", "text/plain", "application/octet-stream"))
    }
    val signIn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (data == null) {
            vm.finishDriveSignIn()
            onSignInCancelled()
            return@rememberLauncherForActivityResult
        }
        GoogleSignIn.getSignedInAccountFromIntent(data).addOnCompleteListener { task ->
            try {
                if (task.isSuccessful) {
                    vm.connectDrive(activity, task.result)
                    vm.setIsAuthorized(true)
                } else {
                    val error = task.exception
                    if (error != null && (error as? ApiException)?.statusCode != GoogleSignInStatusCodes.SIGN_IN_CANCELLED) {
                        vm.failDriveConnection(error)
                    }
                    onSignInCancelled()
                }
            } finally {
                vm.finishDriveSignIn()
            }
        }
    }
    fun requestSignIn() {
        if (!vm.startDriveSignIn()) return
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail().requestProfile().requestScopes(Scope(DriveScopes.DRIVE_APPDATA)).build()
        try {
            signIn.launch(GoogleSignIn.getClient(activity, options).signInIntent)
        } catch (error: ActivityNotFoundException) {
            vm.finishDriveSignIn()
            vm.failDriveConnection(error)
            onSignInCancelled()
        }
    }
    fun reconnect() {
        vm.dismissOperationError()
        val account = GoogleSignIn.getLastSignedInAccount(activity)
        if (account == null) requestSignIn() else vm.connectDrive(activity, account)
    }
    val authorize = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val authorized = result.resultCode == Activity.RESULT_OK
        if (authorized) reconnect()
        onDriveAuthorizationResult(authorized)
    }

    LaunchedEffect(vm) {
        if (reconnectOnEntry && vm.isAuthorized.value == true &&
            vm.driveServiceHelper.value == null && vm.driveSignInPending.value != true
        ) {
            val account = GoogleSignIn.getLastSignedInAccount(activity)
            if (driveAvailable && account != null) vm.connectDrive(activity, account) else vm.setIsAuthorized(false)
        }
    }

    val saving by vm.savingTo.observeAsState()
    val restoring by vm.isRestoring.observeAsState(false)
    val backups by vm.driveBackups.observeAsState()
    RouteBackHandler(enabled = (saving != null || restoring) && backups == null) {
        feedback.show(R.string.backup_wait)
    }
    val operation by vm.operationSucceeded.observeAsState()
    val error by vm.operationError.observeAsState()
    val active = LocalRouteActive.current
    LaunchedEffect(operation, active) {
        if (!active) return@LaunchedEffect
        if (operation == SynchronizationViewModel.CompletedOperation.RESTORED && onRestored != null) {
            vm.operationSucceeded.value = null
            onRestored()
            return@LaunchedEffect
        }
        val message = when (operation) {
            null -> return@LaunchedEffect
            SynchronizationViewModel.CompletedOperation.FILE_SAVED -> R.string.backup_file_saved
            SynchronizationViewModel.CompletedOperation.DRIVE_SAVED -> R.string.backup_drive_saved
            // Root destinations reload their repositories when they return to RESUMED.
            SynchronizationViewModel.CompletedOperation.RESTORED -> R.string.backup_records_restored
        }
        feedback.show(message)
        vm.operationSucceeded.value = null
    }
    LaunchedEffect(error, active) {
        if (active && error != null) {
            snackbar.currentSnackbarData
                ?.takeIf { it.visuals.message == activity.getString(R.string.backup_wait) }?.dismiss()
            val recoverable = error as? UserRecoverableAuthIOException
            if (recoverable != null) {
                vm.dismissOperationError()
                if (canRequestDriveAuthorization()) authorize.launch(recoverable.intent)
            }
        }
    }

    content(
        BackupActivityActions(
            driveAvailable = driveAvailable,
            snackbar = snackbar,
            feedback = feedback,
            exportFile = { export("${activity.getString(R.string.app_name)}-backup.json") },
            pickingFile = pickingFile,
            importFile = ::importFile,
            signIn = ::requestSignIn,
            reconnect = ::reconnect,
        ),
    )
}

@Composable
private fun <Input> rememberBackupDocumentPicker(
    activity: MainActivity,
    picker: SystemPicker,
    contract: ActivityResultContract<Input, Uri?>,
    requiredGrant: Int,
    onFailure: () -> Unit,
    onResult: (Uri?) -> Unit,
): (Input) -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = contract.parseResult(result.resultCode, result.data)
        val hasDocumentGrant = uri?.scheme == ContentResolver.SCHEME_CONTENT &&
            activity.checkUriPermission(uri, Process.myPid(), Process.myUid(), requiredGrant) ==
            PackageManager.PERMISSION_GRANTED
        activity.completeSystemPicker(picker, resumeSession = result.resultCode == Activity.RESULT_CANCELED || hasDocumentGrant)
        onResult(uri)
    }
    return { input ->
        try {
            val intent = contract.createIntent(activity, input)
            launcher.launch(activity.prepareSystemPickerIntent(picker, intent))
        } catch (_: ActivityNotFoundException) {
            activity.completeSystemPicker(picker, false)
            onFailure()
        } catch (_: SecurityException) {
            activity.completeSystemPicker(picker, false)
            onFailure()
        }
    }
}

internal class BackupFeedback(
    private val activity: Activity,
    private val snackbar: SnackbarHostState,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null

    fun show(@StringRes message: Int) {
        val text = activity.getString(message)
        if (snackbar.currentSnackbarData?.visuals?.message == text) return
        job?.cancel()
        job = scope.launch { snackbar.showSnackbar(text, withDismissAction = true) }
    }
}

private fun SynchronizationViewModel.connectDrive(activity: Activity, account: GoogleSignInAccount) {
    val credential = GoogleAccountCredential.usingOAuth2(activity.applicationContext, listOf(DriveScopes.DRIVE_APPDATA))
    credential.selectedAccount = account.account
    setUser(account.displayName, account.email)
    val drive = Drive.Builder(AndroidHttp.newCompatibleTransport(), GsonFactory(), credential)
        .setApplicationName(BuildConfig.APPLICATION_ID).build()
    val helper = DriveServiceHelper(drive)
    setDriveServiceHelper(helper)
    helper.queryFiles(SynchronizationViewModel.BACKUP_FILE_NAME)
        .addOnSuccessListener { if (driveServiceHelper.value === helper) setFileId(it.files.firstOrNull()?.id) }
        .addOnFailureListener { if (driveServiceHelper.value === helper) failDriveConnection(it) }
}
