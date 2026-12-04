package com.breckneck.debtbook.settings.main

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.MainViewModel
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.SettingsRow

@Composable
internal fun SettingsScreen(
    vm: SettingsViewModel,
    hostInsets: PaddingValues,
    main: MainViewModel,
    onBackup: () -> Unit,
    onRate: () -> Unit,
    onAppSecurity: () -> Unit,
    onDefaultCurrency: () -> Unit,
    onAppearance: () -> Unit,
    devMenuRow: (@Composable () -> Unit)?,
    onExternal: (Int) -> Unit,
) {
    val colors = bubbleColors()
    val defaultCurrency by vm.defaultCurrency.observeAsState("")
    val theme by main.appTheme.observeAsState()
    val locked by main.isPINCodeEnabled.observeAsState(false)

    BubbleScaffold(
        hostInsets = hostInsets,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = bubbleRootTitleTopPadding, bottom = 16.dp),
        tabs = { BubbleScreenTabs(MainTab.SETTINGS) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            BubbleRootTitle(stringResource(R.string.settings))
            SettingsSection(stringResource(R.string.application), Icons.Outlined.Tune) {
                SettingsRow(stringResource(R.string.default_currency), value = currencyLabel(defaultCurrency), onClick = onDefaultCurrency)
                HorizontalDivider(color = colors.border)
                SettingsRow(stringResource(R.string.app_theme), value = stringResource(AppTheme.fromPreference(theme).label), onClick = onAppearance)
                devMenuRow?.invoke()
            }
            SettingsSection(stringResource(R.string.settings_data_security), Icons.Outlined.Lock) {
                SettingsRow(stringResource(R.string.synchronization), value = stringResource(R.string.backup_formats), onClick = onBackup)
                HorizontalDivider(color = colors.border)
                SettingsRow(
                    stringResource(R.string.pin_code_lock),
                    value = stringResource(if (locked) R.string.pin_on else R.string.pin_off),
                    onClick = onAppSecurity,
                )
            }
            SettingsSection(stringResource(R.string.info), Icons.Outlined.Info) {
                SettingsRow(stringResource(R.string.rate_app), onClick = onRate)
                for (label in listOf(R.string.write_email_to_developer, R.string.support_us, R.string.privacy_policy)) {
                    HorizontalDivider(color = colors.border)
                    SettingsRow(stringResource(label)) { onExternal(label) }
                }
                HorizontalDivider(color = colors.border)
                SettingsRow(stringResource(R.string.app_version), value = BuildConfig.VERSION_NAME)
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, icon: ImageVector, content: @Composable () -> Unit) {
    val colors = bubbleColors()
    Column {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, Modifier.size(18.dp), tint = colors.action)
            Text(
                title, Modifier.semantics { heading() },
                color = colors.ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            )
        }
        HorizontalDivider(color = colors.border)
        content()
    }
}
