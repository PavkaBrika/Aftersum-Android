package com.breckneck.debtbook.settings.main

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.theme.LocalDebtBookDarkTheme
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.SettingsChoiceRow
import kotlinx.coroutines.launch

@Composable
internal fun AppearanceScreen(
    selectedTheme: AppTheme,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    onThemeSelected: (AppTheme) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val target = if (LocalDebtBookDarkTheme.current) 1f else 0f
    val darkFraction = remember { Animatable(target) }
    LaunchedEffect(target, selectedTheme) {
        if (darkFraction.targetValue == target || !context.screenAnimationsEnabled()) {
            darkFraction.snapTo(target)
        } else {
            darkFraction.animateTo(target, tween(220))
        }
    }

    BubbleScaffold(
        hostInsets = hostInsets,
        topBar = { BubbleTopBar(stringResource(R.string.app_theme), onBack, hostInsets, action = {}) },
    ) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
            BubbleGroup(Modifier.selectableGroup()) {
                AppTheme.entries.forEachIndexed { index, theme ->
                    if (index > 0) HorizontalDivider(color = bubbleColors().border)
                    SettingsChoiceRow(stringResource(theme.label), selected = theme == selectedTheme) {
                        if (theme == selectedTheme) {
                            scope.launch { darkFraction.snapTo(target) }
                        } else {
                            onThemeSelected(theme)
                        }
                    }
                }
            }
            ThemePreview(darkFraction.asState())
        }
    }
}
