package com.breckneck.debtbook.settings.ads

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleBottomSheet
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.debtbook.core.ui.components.BubbleTextFieldRow
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.openSettingsIntent
import java.text.NumberFormat

internal const val PURCHASE_OFFER_URL = "https://pavkabrika.github.io/Aftersum-Android/offer.html"
internal const val PURCHASE_SUPPORT_EMAIL = "p.brichkin@gmail.com"

@Composable
internal fun RemoveAdsScreen(
    viewModel: RemoveAdsViewModel,
    insets: PaddingValues,
    openRestore: Boolean,
    onBack: () -> Unit,
    onCheckout: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BubbleScaffold(
        hostInsets = insets,
        topBar = { BubbleTopBar(stringResource(R.string.remove_ads), onBack, insets) },
    ) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
            PurchaseContent(viewModel, state, openRestore, onCheckout)
        }
    }
}

@Composable
private fun PurchaseContent(
    viewModel: RemoveAdsViewModel,
    state: RemoveAdsUiState,
    openRestore: Boolean,
    onCheckout: () -> Unit,
) {
    val context = LocalContext.current
    val colors = bubbleColors()
    var restoreSheet by rememberSaveable { mutableStateOf(openRestore) }
    val status = state.purchase
    var supportSheet by rememberSaveable(status?.state) { mutableStateOf<PurchaseSupportTopic?>(null) }
    val recoverySheetCode = status?.takeIf { it.showRecoverySheet }?.recoveryCode
    val headline = if (status?.state == PurchaseState.Owned) {
        R.string.remove_ads_owned
    } else {
        R.string.remove_ads_offer
    }
    BubbleGroup {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(headline),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            PurchaseProgressIndicator(state.busy)
            if (!viewModel.available) {
                Text(stringResource(R.string.remove_ads_unavailable), color = colors.muted)
                return@Column
            }
            if (BuildConfig.DEBUG) {
                Text(
                    stringResource(R.string.remove_ads_test_mode),
                    color = colors.muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            val info = state.message ?: when (status?.state) {
                PurchaseState.Refunded -> R.string.remove_ads_refunded
                PurchaseState.Moved -> R.string.remove_ads_moved
                PurchaseState.Owned, PurchaseState.Pending -> null
                else -> when {
                    state.canPay -> if (BuildConfig.DEBUG) null else R.string.remove_ads_purchase_type
                    !state.busy && status != null -> R.string.remove_ads_unavailable
                    else -> null
                }
            }
            if (status?.state == PurchaseState.Pending) {
                Column {
                    PurchaseStatusMessage(
                        if (state.awaitingPaymentConfirmation) R.string.remove_ads_pending
                        else R.string.remove_ads_payment_unconfirmed,
                    )
                    PurchaseSupportLink(R.string.remove_ads_payment_problem) {
                        supportSheet = PurchaseSupportTopic.Payment
                    }
                }
            }
            info?.let { PurchaseStatusMessage(it) }
            val checkoutLabel = when (status?.takeIf { state.canPay }?.state) {
                PurchaseState.Available, PurchaseState.Refunded, PurchaseState.Moved -> R.string.remove_ads_buy
                PurchaseState.Pending -> R.string.remove_ads_continue
                else -> null
            }
            if (status != null && checkoutLabel != null) {
                val price = NumberFormat.getNumberInstance().format(status.priceKopecks / 100.0)
                BubbleButton(onCheckout, Modifier.fillMaxWidth(), enabled = !state.busy) {
                    Text(stringResource(checkoutLabel, price))
                }
            }
            if (!state.canPay || status?.state == PurchaseState.Pending || status?.state == PurchaseState.Owned || state.message != null) {
                BubbleOutlinedButton(viewModel::refresh, Modifier.fillMaxWidth(), enabled = !state.busy) {
                    Text(stringResource(R.string.remove_ads_check))
                }
            }
            if (status != null && status.state != PurchaseState.Owned) {
                BubbleOutlinedButton({ restoreSheet = true }, Modifier.fillMaxWidth(), enabled = !state.busy) {
                    Text(stringResource(R.string.remove_ads_restore))
                }
            }
            if (!BuildConfig.DEBUG && checkoutLabel != null) {
                val consent = AnnotatedString.fromHtml(
                    htmlString = stringResource(R.string.remove_ads_offer_consent, PURCHASE_OFFER_URL),
                    linkStyles = TextLinkStyles(
                        style = SpanStyle(color = colors.action, textDecoration = TextDecoration.Underline),
                    ),
                    linkInteractionListener = LinkInteractionListener {
                        context.openSettingsIntent(Intent(Intent.ACTION_VIEW, PURCHASE_OFFER_URL.toUri()))
                    },
                )
                Text(
                    text = if (state.busy) AnnotatedString(consent.text) else consent,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                    color = colors.muted,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
    AnimatedContent(
        targetState = status?.recoveryCode.takeIf { recoverySheetCode == null },
        transitionSpec = { (fadeIn(tween(220)) togetherWith fadeOut(tween(160))).using(null) },
        label = "Recovery code",
    ) { code ->
        if (code == null) return@AnimatedContent
        BubbleGroup(Modifier.padding(top = 12.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.remove_ads_recovery_title),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                RecoveryCode(code)
                if (status?.state == PurchaseState.Owned && status.order != null) {
                    PurchaseSupportLink(R.string.remove_ads_request_refund) { supportSheet = PurchaseSupportTopic.Refund }
                }
            }
        }
    }
    if (restoreSheet) {
        RestorePurchaseSheet(
            busy = state.busy,
            restored = status?.state == PurchaseState.Owned,
            error = state.restoreMessage?.let { stringResource(it) },
            onEdit = viewModel::clearRestoreMessage,
            onRestore = viewModel::restore,
            transfer = state.transfer,
            analytics = viewModel.analytics,
            onDismiss = {
                restoreSheet = false
                viewModel.clearRestoreMessage()
            },
        )
    } else if (supportSheet == PurchaseSupportTopic.Refund && status?.state == PurchaseState.Owned) {
        PurchaseSupportSheet(PurchaseSupportTopic.Refund, status.order, onDismiss = { supportSheet = null })
    } else if (supportSheet == PurchaseSupportTopic.Payment && status?.state == PurchaseState.Pending) {
        PurchaseSupportSheet(PurchaseSupportTopic.Payment, status.order, onDismiss = { supportSheet = null })
    } else if (recoverySheetCode != null) {
        BubbleBottomSheet(onDismiss = { viewModel.dismissRecoverySheet(recoverySheetCode) }) { enabled, close ->
            BubbleSheetHeader(stringResource(R.string.remove_ads_recovery_title), close, enabled = enabled)
            RecoveryCode(recoverySheetCode, copyEnabled = enabled, onCopied = close)
        }
    }
}

@Composable
private fun PurchaseStatusMessage(@StringRes message: Int) {
    Text(
        stringResource(message),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = bubbleColors().muted,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun PurchaseProgressIndicator(visible: Boolean) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)) + expandVertically(tween(200), expandFrom = Alignment.Top),
        exit = fadeOut(tween(150)) + shrinkVertically(tween(160), shrinkTowards = Alignment.Top),
    ) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun RecoveryCode(code: String, copyEnabled: Boolean = true, onCopied: () -> Unit = {}) {
    val context = LocalContext.current
    val colors = bubbleColors()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.remove_ads_recovery_hint),
            color = colors.muted,
            style = MaterialTheme.typography.bodyMedium,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = colors.background,
            contentColor = colors.ink,
            border = BorderStroke(1.dp, colors.border),
        ) {
            SelectionContainer {
                Text(
                    text = code,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 14.dp),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        letterSpacing = 0.sp,
                        textAlign = TextAlign.Center,
                        textDirection = TextDirection.Ltr,
                    ),
                    autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
                    maxLines = 1,
                )
            }
        }
        BubbleOutlinedButton(
            onClick = {
                copyCode(context, code)
                onCopied()
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = copyEnabled,
        ) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.remove_ads_copy), Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun RestorePurchaseSheet(
    busy: Boolean,
    restored: Boolean,
    error: String?,
    onEdit: () -> Unit,
    onRestore: (String, String?) -> Unit,
    transfer: TransferOptions?,
    analytics: PurchaseAnalytics,
    onDismiss: () -> Unit,
) {
    val code = rememberTextFieldState()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var openingHelp by remember { mutableStateOf(false) }
    if (showHelp) {
        RecoveryHelpSheet(onDismiss = { showHelp = false })
        return
    }
    BubbleBottomSheet(
        onDismiss = {
            if (openingHelp && !restored) {
                openingHelp = false
                showHelp = true
            } else {
                onDismiss()
            }
        },
        dismissEnabled = !busy,
        hideRequested = restored || openingHelp,
    ) { enabled, close ->
        if (transfer != null) {
            TransferContent(
                options = transfer, enabled = enabled, busy = busy, error = error,
                analytics = analytics, close = close,
                onConfirm = { onRestore(code.text.toString(), it) },
            )
            return@BubbleBottomSheet
        }
        BubbleSheetHeader(stringResource(R.string.remove_ads_restore), close, enabled = enabled)
        BubbleGroup {
            BubbleTextFieldRow(
                icon = Icons.Outlined.VpnKey,
                label = stringResource(R.string.remove_ads_recovery_title),
                state = code,
                placeholder = stringResource(R.string.remove_ads_restore_hint),
                enabled = enabled,
                errorMessage = error,
                accepts = { it.length <= 60 },
                onChange = { onEdit() },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
            )
        }
        PurchaseProgressIndicator(busy)
        BubbleButton(
            onClick = {
                keyboard?.hide()
                focus.clearFocus()
                onRestore(code.text.toString(), null)
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled && code.text.isNotBlank(),
        ) {
            Text(stringResource(R.string.remove_ads_restore_action))
        }
        BubbleOutlinedButton(
            onClick = {
                keyboard?.hide()
                focus.clearFocus()
                openingHelp = true
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
        ) {
            Text(stringResource(R.string.remove_ads_forgot_code))
        }
    }
}

@Composable
internal fun PurchaseSupportLink(@StringRes label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = bubbleColors()
    TextButton(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 4.dp)) {
        Text(
            stringResource(label),
            color = if (enabled) colors.action else colors.muted,
            style = MaterialTheme.typography.bodyMedium,
            textDecoration = TextDecoration.Underline,
        )
    }
}

@Composable
private fun RecoveryHelpSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = bubbleColors()
    BubbleBottomSheet(onDismiss = onDismiss) { enabled, close ->
        BubbleSheetHeader(stringResource(R.string.remove_ads_forgot_code), close, enabled = enabled)
        Text(
            stringResource(R.string.remove_ads_forgot_code_instructions),
            color = colors.muted,
            style = MaterialTheme.typography.bodyMedium,
        )
        SelectionContainer {
            Text(
                stringResource(R.string.remove_ads_forgot_code_draft, PURCHASE_SUPPORT_EMAIL),
                color = colors.muted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        BubbleButton(
            onClick = { context.openRecoveryEmail() },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
        ) {
            Text(stringResource(R.string.remove_ads_open_email))
        }
    }
}

private fun Context.openRecoveryEmail() {
    val subject = getString(R.string.remove_ads_recovery_email_subject)
    val body = getString(R.string.remove_ads_recovery_email_body, BuildConfig.VERSION_NAME)
    openPurchaseSupportEmail(subject, body)
}

internal fun Context.openPurchaseSupportEmail(subject: String, body: String) {
    val encodedBody = Uri.encode(body.lineSequence().joinToString("\r\n"))
    val mailto = "mailto:$PURCHASE_SUPPORT_EMAIL?subject=${Uri.encode(subject)}&body=$encodedBody"
    openSettingsIntent(
        Intent(Intent.ACTION_SENDTO, mailto.toUri())
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, body),
    )
}

private fun copyCode(context: Context, code: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(context.getString(R.string.remove_ads_recovery_title), code)
    if (Build.VERSION.SDK_INT >= 24) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
    }
    clipboard.setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < 33) {
        Toast.makeText(context, R.string.remove_ads_copied, Toast.LENGTH_SHORT).show()
    }
}
