package com.breckneck.debtbook.settings.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.StarBorder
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
    onReminders: () -> Unit,
    onBackup: () -> Unit,
    onRate: () -> Unit,
    onAppSecurity: () -> Unit,
    onDefaultCurrency: () -> Unit,
    onAppearance: () -> Unit,
    onRemoveAds: (() -> Unit)?,
    devMenuRow: (@Composable () -> Unit)?,
    onExternal: (Int) -> Unit,
) {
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
            SettingsSection(stringResource(R.string.application)) {
                SettingsRow(
                    stringResource(R.string.default_currency),
                    value = currencyLabel(defaultCurrency),
                    leadingContent = { SettingsIcon(Icons.Outlined.Payments) },
                    onClick = onDefaultCurrency,
                )
                SettingsDivider()
                SettingsRow(
                    stringResource(R.string.app_theme),
                    value = stringResource(AppTheme.fromPreference(theme).label),
                    leadingContent = { SettingsIcon(Icons.Outlined.DarkMode) },
                    onClick = onAppearance,
                )
                SettingsDivider()
                SettingsRow(
                    stringResource(R.string.reminders_title),
                    leadingContent = { SettingsIcon(Icons.Outlined.NotificationsNone) },
                    onClick = onReminders,
                )
                if (onRemoveAds != null) {
                    SettingsDivider()
                    SettingsRow(
                        stringResource(R.string.remove_ads),
                        leadingContent = { SettingsIcon(Icons.Outlined.Block) },
                        onClick = onRemoveAds,
                    )
                }
                devMenuRow?.invoke()
            }
            SettingsSection(stringResource(R.string.settings_data_security)) {
                SettingsRow(
                    stringResource(R.string.synchronization),
                    value = stringResource(R.string.backup_formats),
                    leadingContent = { SettingsIcon(Icons.Outlined.Backup) },
                    onClick = onBackup,
                )
                SettingsDivider()
                SettingsRow(
                    stringResource(R.string.pin_code_lock),
                    value = stringResource(if (locked) R.string.pin_on else R.string.pin_off),
                    leadingContent = { SettingsIcon(Icons.Outlined.Lock) },
                    onClick = onAppSecurity,
                )
            }
            SettingsSection(stringResource(R.string.info)) {
                SettingsRow(
                    stringResource(R.string.rate_app),
                    leadingContent = { SettingsIcon(Icons.Outlined.StarBorder) },
                    onClick = onRate,
                )
                for ((label, icon) in listOf(
                    R.string.write_email_to_developer to Icons.Outlined.Email,
                    R.string.support_us to Icons.Outlined.FavoriteBorder,
                    R.string.privacy_policy to Icons.Outlined.PrivacyTip,
                )) {
                    SettingsDivider()
                    SettingsRow(stringResource(label), leadingContent = { SettingsIcon(icon) }) { onExternal(label) }
                }
                SettingsDivider()
                SettingsRow(
                    stringResource(R.string.app_version),
                    value = BuildConfig.VERSION_NAME,
                    leadingContent = { SettingsIcon(Icons.Outlined.Info) },
                )
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    val colors = bubbleColors()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title, Modifier.padding(start = 4.dp).semantics { heading() },
            color = colors.ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        )
        BubbleGroup(content = content)
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 58.dp),
        color = bubbleColors().border.copy(alpha = .7f),
    )
}

@Composable
private fun SettingsIcon(icon: ImageVector) {
    val colors = bubbleColors()
    Box(
        Modifier.size(32.dp).background(colors.mint, RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(18.dp), tint = colors.onMint)
    }
}
