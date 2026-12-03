package com.breckneck.debtbook.core

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.breckneck.debtbook.auth.SystemPicker

@Composable
internal fun <Input> rememberSystemPhotoPicker(
    picker: SystemPicker,
    contract: ActivityResultContract<Input, Uri?>,
    onFailure: () -> Unit,
    onSelected: (Uri) -> Unit,
): (Input) -> Unit {
    val host = LocalActivity.current as? MainActivity
    val context = LocalContext.current
    val launch = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = contract.parseResult(result.resultCode, result.data)?.takeIf { isGrantedPhoto(context, it) }
        val goalSelectionCanceled = picker == SystemPicker.GOAL_PHOTO && result.resultCode == Activity.RESULT_CANCELED
        host?.completeSystemPicker(picker, resumeSession = uri != null || goalSelectionCanceled)
        if (uri != null) onSelected(uri)
        else if (result.resultCode == Activity.RESULT_OK) onFailure()
    }

    return { input ->
        try {
            val intent = contract.createIntent(context, input)
            launch.launch(host?.prepareSystemPickerIntent(picker, intent) ?: intent)
        } catch (_: ActivityNotFoundException) {
            host?.completeSystemPicker(picker, false)
            onFailure()
        } catch (_: SecurityException) {
            host?.completeSystemPicker(picker, false)
            onFailure()
        }
    }
}

private fun isGrantedPhoto(context: Context, uri: Uri): Boolean {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT ||
        context.checkUriPermission(uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) !=
        PackageManager.PERMISSION_GRANTED
    ) return false
    return try {
        context.contentResolver.getType(uri)?.startsWith("image/") == true
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }
}
