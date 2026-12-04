package com.breckneck.debtbook.debt.create

import android.Manifest.permission.READ_CONTACTS
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.breckneck.debtbook.R
import com.breckneck.debtbook.auth.SystemPicker
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.encodePersonPhoto
import kotlinx.coroutines.launch

// Public contact picker constants from API 37. This app compiles against API 36.
private const val PICK_CONTACTS = "android.provider.action.PICK_CONTACTS"
private const val USE_SYSTEM_PICKER = "android.intent.extra.USE_SYSTEM_CONTACTS_PICKER"
private const val REQUESTED_FIELDS = "android.provider.extra.PICK_CONTACTS_REQUESTED_DATA_FIELDS"
private const val SESSION_AUTHORITY = "com.android.contacts.picker.sessions"
private const val SYSTEM_CONTACT_PICKER_API = 37

@Composable
internal fun rememberDebtContactPicker(
    onContact: (String) -> Unit,
    onPhoto: (String, suspend () -> String) -> Unit,
): () -> Unit {
    val host = LocalActivity.current as? MainActivity ?: return {}
    val context = host.applicationContext
    val picker = SystemPicker.CONTACT
    var showExplanation by rememberSaveable { mutableStateOf(false) }

    fun showPickerError() = Toast.makeText(host, R.string.no_permission, Toast.LENGTH_SHORT).show()

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data?.takeIf {
            result.resultCode == Activity.RESULT_OK && it.scheme == ContentResolver.SCHEME_CONTENT
        }
        val contact = try {
            // The system can prefix the authority with the Android user ID.
            when (uri?.host) {
                SESSION_AUTHORITY -> host.contentResolver.readPickerSession(uri)
                ContactsContract.AUTHORITY -> host.contentResolver.readLegacyContact(uri)
                else -> null
            }
        } catch (_: SecurityException) {
            showPickerError()
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        host.completeSystemPicker(picker, resumeSession = contact != null || result.resultCode == Activity.RESULT_CANCELED)
        if (contact != null) {
            onContact(contact.name)
            val thumbnail = contact.thumbnail
            when {
                contact.photo != null -> onPhoto(contact.name) { encodePersonPhoto(context, contact.photo) }
                thumbnail == null -> Unit
                host.checkSelfPermission(READ_CONTACTS) == PERMISSION_GRANTED ||
                    Build.VERSION.SDK_INT >= SYSTEM_CONTACT_PICKER_API && host.checkUriPermission(
                        thumbnail, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    ) == PERMISSION_GRANTED -> onPhoto(contact.name) { encodePersonPhoto(context, thumbnail) }
            }
        }
    }

    fun openPicker() {
        try {
            val systemPicker = Intent(PICK_CONTACTS).putExtra(USE_SYSTEM_PICKER, true)
                .putStringArrayListExtra(REQUESTED_FIELDS, arrayListOf(StructuredName.CONTENT_ITEM_TYPE, Photo.CONTENT_ITEM_TYPE))
            val intent = systemPicker.takeIf {
                Build.VERSION.SDK_INT >= SYSTEM_CONTACT_PICKER_API && it.resolveActivity(host.packageManager) != null
            } ?: ActivityResultContracts.PickContact().createIntent(host, null)
            launcher.launch(host.prepareSystemPickerIntent(picker, intent))
        } catch (_: ActivityNotFoundException) {
            host.completeSystemPicker(picker, false)
            showPickerError()
        } catch (_: SecurityException) {
            host.completeSystemPicker(picker, false)
            showPickerError()
        }
    }

    val scope = rememberCoroutineScope()
    val requestPhotoAccess = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        scope.launch {
            host.awaitResumeAfterPinCheck()
            if (host.canAccessApp()) openPicker()
        }
    }
    if (showExplanation) {
        val colors = bubbleColors()
        AlertDialog(
            onDismissRequest = { showExplanation = false },
            containerColor = colors.paper,
            titleContentColor = colors.ink,
            textContentColor = colors.ink,
            title = { Text(stringResource(R.string.debt_contact_photo_access_title)) },
            text = { Text(stringResource(R.string.debt_contact_photo_access_message)) },
            confirmButton = {
                TextButton({
                    showExplanation = false
                    requestPhotoAccess.launch(READ_CONTACTS)
                }) { Text(stringResource(R.string.continue_b), color = colors.action) }
            },
            dismissButton = {
                TextButton({
                    showExplanation = false
                    openPicker()
                }) { Text(stringResource(R.string.debt_contact_name_only), color = colors.action) }
            },
        )
    }

    return {
        if (Build.VERSION.SDK_INT < SYSTEM_CONTACT_PICKER_API && host.checkSelfPermission(READ_CONTACTS) != PERMISSION_GRANTED) {
            showExplanation = true
        } else {
            openPicker()
        }
    }
}

private class PickedContact(val name: String, val photo: ByteArray? = null, val thumbnail: Uri? = null)

private fun ContentResolver.readLegacyContact(uri: Uri): PickedContact? =
    query(uri, arrayOf(Contacts.DISPLAY_NAME, Contacts.PHOTO_THUMBNAIL_URI), null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val name = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: return@use null
        val thumbnail = cursor.getString(1)?.let(Uri::parse)?.takeIf {
            it.scheme == ContentResolver.SCHEME_CONTENT && it.host == ContactsContract.AUTHORITY
        }
        PickedContact(name, thumbnail = thumbnail)
    }

private fun ContentResolver.readPickerSession(uri: Uri): PickedContact? =
    query(uri, arrayOf(Contacts.DISPLAY_NAME_PRIMARY, Data.MIMETYPE, Photo.PHOTO), null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val name = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: return@use null
        var photo: ByteArray? = null
        do {
            if (cursor.getString(1) == Photo.CONTENT_ITEM_TYPE) photo = cursor.getBlob(2)
        } while (photo == null && cursor.moveToNext())
        PickedContact(name, photo = photo)
    }
