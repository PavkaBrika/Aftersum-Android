package com.breckneck.debtbook.settings.developer

import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.ui.components.BubbleBottomSheet
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.SettingsRow

@Composable
internal fun DeveloperSettingsEntry() {
    val title = stringResource(R.string.developer_menu)
    var showMenu by rememberSaveable { mutableStateOf(false) }

    HorizontalDivider(color = bubbleColors().border)
    SettingsRow(title, onClick = { showMenu = true })

    if (showMenu) {
        val settings = (LocalContext.current.applicationContext as App).debugAds
        val adsEnabled by settings.enabled.collectAsStateWithLifecycle()
        BubbleBottomSheet(onDismiss = { showMenu = false }) { enabled, close ->
            BubbleSheetHeader(title, onClose = close, enabled = enabled)
            BubbleGroup {
                SettingsRow(
                    title = stringResource(R.string.developer_show_test_ads),
                    detail = stringResource(R.string.developer_test_ads_purchase_hint),
                    checked = adsEnabled,
                    enabled = enabled,
                    onClick = { settings.setEnabled(!adsEnabled) },
                )
            }
        }
    }
}
