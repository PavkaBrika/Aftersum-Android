package com.breckneck.debtbook.settings.main

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleGroupedRow
import com.breckneck.debtbook.core.ui.components.BubblePickerTopBar
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.normalizePickerSearch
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

internal fun languageSearchTerms(tag: String, name: String, locale: Locale): String {
    if (tag.isEmpty()) return "$name\nSystem default".normalizePickerSearch()
    val language = Locale.forLanguageTag(tag)
    return listOf(tag, name, language.getDisplayName(locale), language.getDisplayName(Locale.ENGLISH))
        .joinToString("\n").normalizePickerSearch()
}

@Composable
internal fun LanguageScreen(
    hostInsets: PaddingValues,
    active: Boolean,
    analytics: EntryAnalytics,
    onBack: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val config = LocalConfiguration.current
    var selected by remember(config) { mutableStateOf(selectedLanguage()) }
    var focusTag by rememberSaveable { mutableStateOf<String?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { selected = selectedLanguage() }

    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    val system = stringResource(R.string.language_system)
    val choices = remember(system) { (mapOf("" to system) + appLanguages).toList() }
    val term = query.orEmpty().normalizePickerSearch()
    val results = if (term.isEmpty()) choices else {
        val locale = ConfigurationCompat.getLocales(config)[0] ?: Locale.getDefault()
        val terms = remember(choices, locale) {
            choices.associate { (tag, name) -> tag to languageSearchTerms(tag, name, locale) }
        }
        choices.filter { (tag, _) -> term in terms.getValue(tag) }
    }
    val button = when {
        query == null -> EntryAction.OPEN_LANGUAGE_SEARCH
        query.isNullOrEmpty() -> EntryAction.CLOSE_LANGUAGE_SEARCH
        else -> EntryAction.CLEAR_LANGUAGE_SEARCH
    }
    val shown = rememberSaveable { arrayListOf<String>() }
    LaunchedEffect(active, button) {
        if (active && query != null && button.eventValue !in shown) {
            shown.add(button.eventValue)
            analytics.actionShown(button)
        }
    }

    BubbleScaffold(
        hostInsets = hostInsets,
        scrollBehindBarsWithIme = true,
        topBar = {
            BubblePickerTopBar(
                title = stringResource(R.string.settings_language),
                searchLabel = stringResource(R.string.search_language),
                hostInsets = hostInsets,
                onBack = onBack,
                query = query,
                onQueryChange = {
                    focusTag = null
                    if (query.orEmpty() != it.orEmpty()) list.requestScrollToItem(0)
                    query = it
                },
                onSearchButtonClick = { if (active) analytics.actionPressed(button) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().consumeWindowInsets(padding).selectableGroup(),
            state = list,
            contentPadding = padding,
        ) {
            if (results.isEmpty()) {
                item {
                    BubbleGroup {
                        Text(
                            stringResource(R.string.no_matching_languages),
                            modifier = Modifier.padding(16.dp),
                            color = bubbleColors().muted,
                        )
                    }
                }
            }
            itemsIndexed(results, key = { _, item -> item.first }) { index, (tag, name) ->
                BubbleGroupedRow(index, results.size) {
                    val requester = remember { FocusRequester() }
                    SettingsChoiceRow(
                        name, selected = tag == selected, modifier = Modifier.focusRequester(requester),
                    ) {
                        if (query != null) {
                            focus.clearFocus()
                            query = null
                            if (term.isNotEmpty()) {
                                // Keep the tapped row under the finger when restoring the other languages.
                                val offset = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == tag }?.offset ?: 0
                                list.requestScrollToItem(choices.indexOfFirst { it.first == tag }, -offset)
                            }
                        }
                        focusTag = tag
                        if (tag != selected) {
                            selected = tag
                            onSelect(tag)
                        }
                    }
                    if (focusTag == tag) LaunchedEffect(Unit) {
                        requester.requestFocus()
                        focusTag = null
                    }
                }
            }
        }
    }
}
