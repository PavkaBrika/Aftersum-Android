package com.breckneck.debtbook.debt

import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.breckneck.debtbook.auth.SystemPicker
import com.breckneck.debtbook.core.rememberSystemPhotoPicker

@Composable
internal fun rememberDebtPhotoPicker(onFailure: () -> Unit, onSelected: (Uri) -> Unit): () -> Unit {
    val contract = remember { ActivityResultContracts.PickVisualMedia() }
    val pickPhoto = rememberSystemPhotoPicker(SystemPicker.PERSON_PHOTO, contract, onFailure, onSelected)
    return { pickPhoto(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}
