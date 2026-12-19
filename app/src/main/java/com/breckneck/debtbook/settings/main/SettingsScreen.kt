package com.breckneck.debtbook.settings.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.ui.components.BubbleRootTitle
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleScreenTabs
import com.breckneck.debtbook.core.ui.components.bubbleRootTitleTopPadding
import com.breckneck.debtbook.core.ui.components.currencyLabel
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.settings.SettingsRow

private val SectionInset = 14.dp

@Composable
internal fun SettingsScreen(
    hostInsets: PaddingValues,
    defaultCurrency: String,
    theme: AppTheme,
    pinEnabled: Boolean,
    adRemovalPurchased: Boolean,
    onReminders: () -> Unit,
    onBackup: () -> Unit,
    onRate: () -> Unit,
    onAppSecurity: () -> Unit,
    onDefaultCurrency: () -> Unit,
    onAppearance: () -> Unit,
    onRemoveAds: (() -> Unit)?,
    onTools: () -> Unit,
    devMenuRow: (@Composable () -> Unit)?,
    onExternal: (Int) -> Unit,
) {
    BubbleScaffold(
        hostInsets = hostInsets,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = bubbleRootTitleTopPadding, bottom = 16.dp),
        tabs = { BubbleScreenTabs(MainTab.SETTINGS) },
    ) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
            BubbleRootTitle(stringResource(R.string.settings))
            Spacer(Modifier.height(12.dp))
            if (devMenuRow != null) {
                SettingsCard(content = devMenuRow)
                Spacer(Modifier.height(14.dp))
            }
            if (onRemoveAds != null && !adRemovalPurchased) {
                SettingsAdOffer(onRemoveAds)
                Spacer(Modifier.height(20.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SettingsSection(stringResource(R.string.application)) {
                    val adManagement = onRemoveAds?.takeIf { adRemovalPurchased }
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(start = SectionInset, end = SectionInset, bottom = 10.dp)
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SettingsTile(
                            onClick = onAppearance,
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 139.dp),
                        ) {
                            CompactTileContent(
                                stringResource(R.string.settings_theme),
                                stringResource(theme.label),
                                R.drawable.settings_theme,
                            )
                        }
                        SettingsTile(
                            onClick = onDefaultCurrency,
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 139.dp),
                        ) {
                            CompactTileContent(
                                stringResource(R.string.settings_currency),
                                currencyLabel(defaultCurrency),
                                R.drawable.settings_currency,
                            )
                        }
                    }
                    Box(Modifier.padding(start = SectionInset, end = SectionInset, bottom = if (adManagement != null) 12.dp else SectionInset)) {
                        WideSettingsTile(
                            stringResource(R.string.reminders_title),
                            stringResource(R.string.settings_reminders_detail),
                            R.drawable.settings_reminders,
                            onReminders,
                        )
                    }
                    HorizontalDivider(Modifier.padding(horizontal = SectionInset), color = bubbleColors().border)
                    Box(Modifier.planExposure(PlanAction.OPEN_TOOLS)) {
                        SettingsRow(
                            title = stringResource(if (BuildConfig.PLUS_ENABLED) R.string.subscription_tools else R.string.features_title),
                            detail = stringResource(if (BuildConfig.PLUS_ENABLED) R.string.subscription_summary else R.string.features_summary),
                            leadingContent = {
                                SettingsIcon(if (BuildConfig.PLUS_ENABLED) Icons.Outlined.WorkspacePremium else Icons.Outlined.AutoAwesome)
                            },
                            horizontalPadding = SectionInset,
                            onClick = planClick(PlanAction.OPEN_TOOLS, onTools),
                        )
                    }
                    if (adManagement != null) {
                        HorizontalDivider(Modifier.padding(horizontal = SectionInset), color = bubbleColors().border)
                        SettingsRow(
                            title = stringResource(R.string.remove_ads_manage),
                            detail = stringResource(R.string.remove_ads_owned),
                            leadingContent = { SettingsIcon(Icons.Outlined.Block) },
                            horizontalPadding = SectionInset,
                            onClick = adManagement,
                        )
                    }
                }
                SettingsSection(stringResource(R.string.settings_data_security)) {
                    Column(
                        Modifier.padding(start = SectionInset, end = SectionInset, bottom = SectionInset),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        WideSettingsTile(
                            stringResource(R.string.synchronization),
                            stringResource(R.string.backup_formats),
                            R.drawable.settings_backup,
                            onBackup,
                        )
                        WideSettingsTile(
                            stringResource(R.string.pin_code_lock),
                            stringResource(if (pinEnabled) R.string.pin_on else R.string.pin_off),
                            R.drawable.settings_lock,
                            onAppSecurity,
                        )
                    }
                }
                AboutSettingsSection(onRate, onExternal)
            }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    val colors = bubbleColors()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.paper,
        contentColor = colors.ink,
        shadowElevation = 0.dp,
        content = content,
    )
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    SettingsCard {
        // Apply insets to content, not to the card: interactive rows can reach its edges.
        Column {
            Text(
                title,
                Modifier.padding(start = SectionInset, top = SectionInset, end = SectionInset, bottom = 12.dp)
                    .semantics { heading() },
                style = MaterialTheme.typography.titleMedium.bubbleHeading().copy(lineHeight = 20.sp),
            )
            content()
        }
    }
}

@Composable
private fun AboutSettingsSection(onRate: () -> Unit, onExternal: (Int) -> Unit) {
    SettingsSection(stringResource(R.string.info)) {
        Column(Modifier.padding(bottom = SectionInset)) {
            AboutRow(R.string.rate_app, Icons.Outlined.StarBorder, onClick = onRate)
            for ((label, icon) in listOf(
                R.string.write_email_to_developer to Icons.Outlined.Email,
                R.string.support_us to Icons.Outlined.FavoriteBorder,
                R.string.privacy_policy to Icons.Outlined.PrivacyTip,
            )) {
                AboutDivider()
                AboutRow(label, icon) { onExternal(label) }
            }
            AboutDivider()
            AboutRow(R.string.app_version, Icons.Outlined.Info, value = BuildConfig.VERSION_NAME)
        }
    }
}

@Composable
private fun AboutDivider() {
    HorizontalDivider(
        Modifier.padding(start = SectionInset + 42.dp, end = SectionInset),
        color = bubbleColors().border.copy(alpha = .7f),
    )
}

@Composable
private fun AboutRow(label: Int, icon: ImageVector, value: String? = null, onClick: (() -> Unit)? = null) {
    SettingsRow(
        title = stringResource(label),
        value = value,
        leadingContent = { SettingsIcon(icon) },
        horizontalPadding = SectionInset,
        onClick = onClick,
    )
}

@Composable
internal fun SettingsIcon(icon: ImageVector) {
    val colors = bubbleColors()
    Box(
        Modifier.size(32.dp).background(colors.mint, RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(18.dp), tint = colors.onMint)
    }
}

@Composable
private fun SettingsTile(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(bubbleColors().fill)
            .clickable(role = Role.Button, onClick = onClick),
    ) { content() }
}

@Composable
private fun CompactTileContent(title: String, value: String, art: Int) {
    val sidePadding = if (LocalDensity.current.fontScale > 1.3f) 8.dp else 13.dp
    // Keep separate vertical space for the art so wrapped labels can grow the whole row.
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        TileText(title, value, Modifier.padding(horizontal = sidePadding))
        Spacer(Modifier.weight(1f))
        AsyncImage(art, null, Modifier.align(Alignment.End).size(96.dp, 80.dp))
    }
}

@Composable
private fun WideSettingsTile(title: String, value: String, art: Int, onClick: () -> Unit) {
    val artWidth = if (LocalDensity.current.fontScale > 1.3f) 78.dp else 108.dp
    SettingsTile(onClick, Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 92.dp), verticalAlignment = Alignment.CenterVertically) {
            TileText(title, value, Modifier.weight(1f).padding(start = 15.dp, top = 14.dp, bottom = 14.dp))
            AsyncImage(art, null, Modifier.align(Alignment.Bottom).size(artWidth, artWidth * (5f / 6f)))
        }
    }
}

@Composable
private fun TileText(title: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title, style = MaterialTheme.typography.titleMedium.bubbleHeading().copy(fontSize = 17.sp, lineHeight = 20.sp),
        )
        Text(value, color = bubbleColors().muted, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp))
    }
}
