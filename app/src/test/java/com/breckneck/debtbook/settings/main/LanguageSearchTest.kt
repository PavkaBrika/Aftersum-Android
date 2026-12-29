package com.breckneck.debtbook.settings.main

import com.breckneck.debtbook.core.ui.components.normalizePickerSearch
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageSearchTest {
    private val russian = Locale.forLanguageTag("ru")

    private fun matches(query: String): List<String> {
        val term = query.normalizePickerSearch()
        return appLanguages.filter { (tag, name) ->
            term in languageSearchTerms(tag, name, russian)
        }.keys.toList()
    }

    @Test fun findsTheNativeLocalizedAndEnglishNames() {
        assertEquals(listOf("de"), matches("Deutsch"))
        assertEquals(listOf("de"), matches("немецкий"))
        assertEquals(listOf("de"), matches("German"))
        assertEquals(listOf("fr"), matches("  FRANCAIS  "))
        assertEquals(listOf("ar"), matches("العربية"))
    }

    @Test fun keepsRegionalVariantsDistinct() {
        assertEquals(listOf("pt-BR", "pt-PT"), matches("portugues"))
        assertEquals(listOf("pt-PT"), matches("PT-pt"))
        assertEquals(listOf("zh-Hant"), matches("zh-hant"))
    }

    @Test fun findsTheSystemChoiceInBothLanguages() {
        val terms = languageSearchTerms("", "Как в системе", russian)
        assertTrue("в системе" in terms)
        assertTrue("system default" in terms)
    }
}
