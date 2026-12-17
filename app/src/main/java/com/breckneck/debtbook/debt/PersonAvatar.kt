package com.breckneck.debtbook.debt

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import com.breckneck.debtbook.core.ui.theme.LocalDebtBookDarkTheme
import com.breckneck.debtbook.core.ui.theme.bubbleBadgeShape
import com.breckneck.debtbook.core.ui.theme.bubbleDisplayFont
import com.breckneck.deptbook.domain.backup.BackupCodec
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun PersonAvatar(id: Int, name: String, photo: String?, size: Dp = 38.dp) {
    val bytes = remember(photo) { photo?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() } }
    val letters = remember(name) { initials(name) }
    val hue = avatarColors[id.mod(avatarColors.size)]
    val dark = LocalDebtBookDarkTheme.current
    val background = lerp(hue, if (dark) Color.Black else Color.White, if (dark) .43f else .85f)
    val ink = if (dark) lerp(hue, Color.White, .78f) else hue
    Box(
        Modifier.size(size).clip(bubbleBadgeShape).background(background).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (letters.isEmpty()) {
            Icon(Icons.Outlined.Person, null, Modifier.size(size * .55f), tint = ink)
        } else {
            val single = letters.codePointCount(0, letters.length) == 1
            Text(
                letters, color = ink, maxLines = 1, fontFamily = bubbleDisplayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = with(LocalDensity.current) { (size * if (single) .45f else .36f).toSp() },
            )
        }
        if (bytes != null) {
            AsyncImage(bytes, contentDescription = null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
    }
}

private val avatarColors = listOf(
    Color(0xFF385E85), Color(0xFF885336), Color(0xFF186557),
    Color(0xFF535D84), Color(0xFF84546A), Color(0xFF456858),
)

private val namePart = Regex("[\\p{L}\\p{N}][^\\s]*")

internal fun initials(name: String): String {
    val words = namePart.findAll(name).take(2)
    return words.joinToString("") { String(Character.toChars(Character.toUpperCase(it.value.codePointAt(0)))) }
}

internal suspend fun encodePersonPhoto(context: Context, uri: Uri): String = encodePhoto(context, uri)

internal suspend fun encodePersonPhoto(context: Context, bytes: ByteArray): String = encodePhoto(context, bytes)

private suspend fun encodePhoto(context: Context, source: Any): String = withContext(Dispatchers.IO) {
    val request = ImageRequest.Builder(context)
        .data(source).size(192).scale(Scale.FIT).precision(Precision.EXACT).allowHardware(false)
        .memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED)
        .build()
    val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image
        ?: error("Could not read photo")
    val bitmap = image.toBitmap()
    val output = ByteArrayOutputStream()
    check(bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output))
    val encoded = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    require(encoded.length <= BackupCodec.MAX_PERSON_PHOTO_CHARACTERS) { "Person photo is too large" }
    encoded
}
