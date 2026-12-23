package com.breckneck.debtbook.settings.main

import androidx.appcompat.app.AppCompatDelegate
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.settings.SettingsChoiceRow
import java.util.Locale

// Stable endonyms, including on Android 6 where some display names are missing.
internal val appLanguages = linkedMapOf(
    "en" to "English", "ru" to "Русский", "de" to "Deutsch", "fr" to "Français",
    "es" to "Español", "pt-BR" to "Português (Brasil)", "pt-PT" to "Português (Portugal)",
    "tr" to "Türkçe", "kk" to "Қазақша", "uk" to "Українська", "pl" to "Polski",
    "it" to "Italiano", "id" to "Bahasa Indonesia", "hi" to "हिन्दी", "vi" to "Tiếng Việt",
    "ja" to "日本語", "ko" to "한국어", "nl" to "Nederlands", "sv" to "Svenska",
    "nb" to "Norsk bokmål", "da" to "Dansk", "fi" to "Suomi", "cs" to "Čeština",
    "ar" to "العربية", "zh-Hant" to "繁體中文",
)

internal fun selectedLanguage(): String {
    val locale = AppCompatDelegate.getApplicationLocales()[0] ?: return ""
    return appLanguages.keys.firstOrNull { it == locale.toLanguageTag() }
        ?: appLanguages.keys.firstOrNull { Locale.forLanguageTag(it).language == locale.language }.orEmpty()
}

@Composable
internal fun currentLanguageLabel(): String {
    val language = remember(LocalConfiguration.current) { mutableStateOf(selectedLanguage()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { language.value = selectedLanguage() }
    return appLanguages[language.value] ?: stringResource(R.string.language_system)
}

@Composable
internal fun LanguageScreen(
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var selected by remember(LocalConfiguration.current) { mutableStateOf(selectedLanguage()) }
    var focusTag by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { selected = selectedLanguage() }

    BubbleScaffold(
        hostInsets = hostInsets,
        topBar = { BubbleTopBar(stringResource(R.string.settings_language), onBack, hostInsets) },
    ) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
            BubbleGroup(Modifier.selectableGroup()) {
                val choices = mapOf("" to stringResource(R.string.language_system)) + appLanguages
                for ((tag, name) in choices) {
                    if (tag.isNotEmpty()) HorizontalDivider(color = bubbleColors().border)
                    SettingsChoiceRow(
                        name, selected = tag == selected,
                        modifier = if (focusTag == tag) Modifier.focusRequester(focus) else Modifier,
                    ) {
                        if (tag != selected) {
                            focusTag = tag
                            selected = tag
                            onSelect(tag)
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(focusTag) {
        if (focusTag != null) focus.requestFocus()
    }
}
