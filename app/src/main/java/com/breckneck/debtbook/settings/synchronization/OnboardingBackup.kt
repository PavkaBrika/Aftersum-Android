package com.breckneck.debtbook.settings.synchronization

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.screenAnimationsEnabled

internal class OnboardingBackupActions(
    val driveAvailable: Boolean,
    val busy: Boolean,
    val hasTransferError: Boolean,
    val openFile: () -> Unit,
    val openDrive: () -> Unit,
    val back: (() -> Unit) -> Unit,
)

@Composable
internal fun OnboardingBackup(
    vm: SynchronizationViewModel,
    activity: MainActivity,
    insets: PaddingValues,
    enabled: Boolean,
    onRestored: () -> Unit,
    content: @Composable (OnboardingBackupActions) -> Unit,
) {
    var openDriveWhenReady by rememberSaveable { mutableStateOf(false) }
    var driveRequested by rememberSaveable { mutableStateOf(false) }
    fun abandonDriveRequest() {
        openDriveWhenReady = false
        driveRequested = false
    }
    val animate = activity.screenAnimationsEnabled()
    BackupActivityIntegration(
        vm, activity,
        onRestored = onRestored,
        onSignInCancelled = ::abandonDriveRequest,
        canRequestDriveAuthorization = {
            openDriveWhenReady = false
            enabled && driveRequested
        },
        onDriveAuthorizationResult = { authorized ->
            if (authorized && enabled && driveRequested) openDriveWhenReady = true else abandonDriveRequest()
        },
    ) { actions ->
        val active = LocalRouteActive.current
        val authorized by vm.isAuthorized.observeAsState(false)
        val connectionRequested = vm.driveServiceHelper.observeAsState().value != null
        val ready by vm.driveReady.observeAsState(false)
        val failed by vm.driveConnectionFailed.observeAsState(false)
        val signingIn by vm.driveSignInPending.observeAsState(false)
        val busy = vm.isRestoring.observeAsState(false).value == true || actions.pickingFile
        val driveBackups by vm.driveBackups.observeAsState()
        val preview by vm.restorePreview.observeAsState()
        val error by vm.operationError.observeAsState()
        LaunchedEffect(active, enabled, openDriveWhenReady, ready, error, authorized, connectionRequested, signingIn) {
            if (!active || !enabled || !openDriveWhenReady) return@LaunchedEffect
            if (ready) {
                openDriveWhenReady = false
                vm.loadDriveBackups()
            } else if (error != null) {
                openDriveWhenReady = false
            } else if (authorized && !connectionRequested && !signingIn) {
                actions.reconnect()
            }
        }
        val canOpenSource = enabled && active && !busy && !signingIn && driveBackups == null && preview == null
        Box(Modifier.fillMaxSize()) {
            content(
                OnboardingBackupActions(
                    driveAvailable = actions.driveAvailable,
                    busy = busy || signingIn,
                    hasTransferError = error != null,
                    openFile = {
                        if (canOpenSource) {
                            abandonDriveRequest()
                            actions.importFile()
                        }
                    },
                    openDrive = {
                        if (canOpenSource && actions.driveAvailable && !openDriveWhenReady) {
                            driveRequested = true
                            openDriveWhenReady = true
                            when {
                                ready -> Unit
                                !authorized -> actions.signIn()
                                !connectionRequested || failed -> actions.reconnect()
                            }
                        }
                    },
                    back = { onBack ->
                        if (!busy && !signingIn) {
                            abandonDriveRequest()
                            vm.dismissOperationError()
                            onBack()
                        }
                    },
                ),
            )
            if (enabled) {
                if ((busy || openDriveWhenReady) && driveBackups == null) {
                    LinearProgressIndicator(
                        Modifier.align(Alignment.BottomCenter).padding(bottom = insets.calculateBottomPadding()).fillMaxWidth(),
                    )
                }
                SnackbarHost(
                    actions.snackbar,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = insets.calculateBottomPadding()),
                )
                BackupRestoreSheets(vm) { onDismiss, scroll, sheetContent ->
                    OnboardingBackupSheet(animate, onDismiss, scroll, sheetContent)
                }
            }
        }
    }
}
