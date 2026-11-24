package com.breckneck.debtbook.settings.ads

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.bubbleScreen
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.openSettingsIntent
import dagger.hilt.android.AndroidEntryPoint
import java.text.NumberFormat
import kotlinx.coroutines.launch

private const val OFFER_URL = "https://pavkabrika.github.io/SimpleDebt-DebtBook-Android/offer.html"

@AndroidEntryPoint
class RemoveAdsFragment : Fragment() {
    private val viewModel by viewModels<RemoveAdsViewModel>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        bubbleScreen(R.id.removeAdsComposeView) { insets ->
            val state by viewModel.state.collectAsStateWithLifecycle()
            BubbleScaffold(
                hostInsets = insets,
                topBar = { BubbleTopBar(stringResource(R.string.remove_ads), ::goBack, insets) },
            ) { padding ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
                    PurchaseContent(state)
                }
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.checkout.collect { url ->
                    requireContext().openSettingsIntent(Intent(Intent.ACTION_VIEW, url.toUri()))
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    @Composable
    private fun PurchaseContent(state: RemoveAdsUiState) {
        val colors = bubbleColors()
        var restoreDialog by remember { mutableStateOf(false) }
        val status = state.purchase
        val owned = status?.state == PurchaseState.Owned || state.playState == PurchaseState.Owned
        val pending = status?.state == PurchaseState.Pending || state.playState == PurchaseState.Pending
        val headline = if (owned) {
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
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!viewModel.available) {
                    Text(stringResource(R.string.remove_ads_unavailable), color = colors.muted)
                    return@Column
                }
                val robokassa = state.route == PaymentRoute.Robokassa
                val playOffer = state.playOffer.takeIf { state.route == PaymentRoute.GooglePlay }
                val info = state.message ?: when {
                    owned -> null
                    pending -> R.string.remove_ads_pending
                    status?.state == PurchaseState.Refunded || state.playState == PurchaseState.Refunded ->
                        R.string.remove_ads_refunded
                    robokassa || playOffer != null -> R.string.remove_ads_purchase_type
                    !state.busy -> R.string.remove_ads_unavailable
                    else -> null
                }
                info?.let {
                    Text(
                        stringResource(it),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = colors.muted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (!owned && robokassa && status != null && state.playState != PurchaseState.Pending) {
                    TextButton(onClick = ::openOffer) {
                        Text(stringResource(R.string.remove_ads_terms))
                    }
                    val price = NumberFormat.getNumberInstance().format(status.priceKopecks / 100.0)
                    if (status.state == PurchaseState.Pending) {
                        BubbleButton(viewModel::startCheckout, Modifier.fillMaxWidth(), enabled = !state.busy) {
                            Text(stringResource(R.string.remove_ads_continue, price))
                        }
                    } else {
                        BubbleButton(viewModel::showCheckoutCode, Modifier.fillMaxWidth(), enabled = !state.busy) {
                            Text(stringResource(R.string.remove_ads_buy, price))
                        }
                    }
                }
                if (!owned && !pending && playOffer != null) {
                    BubbleButton(
                        { viewModel.startPlayCheckout(requireActivity()) },
                        Modifier.fillMaxWidth(),
                        enabled = !state.busy,
                    ) {
                        Text(stringResource(R.string.remove_ads_play_buy, playOffer.price))
                    }
                }
                if (owned || pending || state.message != null || !robokassa) {
                    BubbleOutlinedButton(viewModel::refresh, Modifier.fillMaxWidth(), enabled = !state.busy) {
                        Text(stringResource(R.string.remove_ads_check))
                    }
                }
                state.recoveryCode?.let { code -> RecoveryCode(code) }
                if (!owned && !pending) {
                    if (viewModel.canRestoreFromPlay) {
                        BubbleOutlinedButton(viewModel::restoreFromPlay, Modifier.fillMaxWidth(), enabled = !state.busy) {
                            Text(stringResource(R.string.remove_ads_restore_play))
                        }
                    }
                    BubbleOutlinedButton({ restoreDialog = true }, Modifier.fillMaxWidth(), enabled = !state.busy) {
                        Text(stringResource(if (viewModel.canRestoreFromPlay) R.string.remove_ads_restore_code else R.string.remove_ads_restore))
                    }
                }
            }
        }
        state.checkoutCode?.let { code ->
            AlertDialog(
                onDismissRequest = viewModel::closeCheckoutCode,
                title = { Text(stringResource(R.string.remove_ads_recovery_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.remove_ads_recovery_hint))
                        RecoveryCodeText(code)
                        TextButton(onClick = { copyCode(code) }) {
                            Text(stringResource(R.string.remove_ads_copy))
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = viewModel::startCheckout, enabled = !state.busy) {
                        Text(stringResource(R.string.remove_ads_pay))
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::closeCheckoutCode) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
        if (restoreDialog) RestoreDialog {
            restoreDialog = false
            it?.let(viewModel::restore)
        }
    }

    @Composable
    private fun RecoveryCode(code: String) {
        Text(stringResource(R.string.remove_ads_recovery_title), fontWeight = FontWeight.SemiBold)
        RecoveryCodeText(code)
        TextButton(onClick = { copyCode(code) }) {
            Text(stringResource(R.string.remove_ads_copy))
        }
    }

    @Composable
    private fun RecoveryCodeText(code: String) {
        val lines = code.split('-').chunked(2).joinToString("\n") { it.joinToString("-") }
        SelectionContainer {
            Text(lines, style = MaterialTheme.typography.bodyLarge, fontFamily = FontFamily.Monospace)
        }
    }

    @Composable
    private fun RestoreDialog(close: (String?) -> Unit) {
        var code by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { close(null) },
            title = { Text(stringResource(R.string.remove_ads_restore)) },
            text = {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.take(60) },
                    label = { Text(stringResource(R.string.remove_ads_recovery_title)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = { close(code) }, enabled = code.isNotBlank()) {
                    Text(stringResource(R.string.remove_ads_restore_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { close(null) }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    private fun copyCode(code: String) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(getString(R.string.remove_ads_recovery_title), code)
        if (Build.VERSION.SDK_INT >= 24) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
        }
        clipboard.setPrimaryClip(clip)
        if (Build.VERSION.SDK_INT < 33) {
            Toast.makeText(requireContext(), R.string.remove_ads_copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openOffer() {
        requireContext().openSettingsIntent(Intent(Intent.ACTION_VIEW, OFFER_URL.toUri()))
    }

    private fun goBack() {
        val nav = findNavController()
        if (nav.currentDestination?.id == R.id.removeAdsFragment) nav.popBackStack()
    }
}
