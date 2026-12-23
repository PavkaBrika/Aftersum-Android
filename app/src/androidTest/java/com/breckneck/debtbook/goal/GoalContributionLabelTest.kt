package com.breckneck.debtbook.goal

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.goal.details.goalContributionCount
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class GoalContributionLabelTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun label(language: String, count: Int): String {
        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(language))
        }
        return context.createConfigurationContext(configuration).resources.goalContributionCount(count)
    }

    @Test fun onePaymentIsNotAMonthlySchedule() {
        assertEquals("1 setoran", label("id-ID", 1))
        assertEquals("2 setoran · satu per bulan", label("id-ID", 2))
        assertEquals("1 lần góp", label("vi-VN", 1))
        assertEquals("2 lần góp · mỗi tháng một lần", label("vi-VN", 2))
    }

    @Test fun singleDepositsAreNotDescribedAsRecurringInTheNewLocales() {
        val singles = mapOf(
            "ja-JP" to "全1回",
            "ko-KR" to "총 1회",
            "zh-TW" to "共 1 筆",
            "nl-NL" to "1 storting",
            "sv-SE" to "1 insättning",
            "nb-NO" to "1 innskudd",
            "da-DK" to "1 indbetaling",
            "fi-FI" to "1 talletus",
            "cs-CZ" to "1 vklad",
        )
        for ((tag, text) in singles) assertEquals(tag, text, label(tag, 1))
        assertEquals("عدد الدفعات: \u20661\u2069", label("ar-EG", 1).replace('١', '1'))
        assertEquals("毎月1回、全2回", label("ja-JP", 2))
        assertEquals("2 insättningar · en i månaden", label("sv-SE", 2))
    }

    @Test fun singularNounsCanAlsoDescribeRecurringContributions() {
        assertEquals("1 внесок", label("uk-UA", 1))
        assertEquals("21 внесок · один на місяць", label("uk-UA", 21))
        assertEquals("1 взнос", label("ru-RU", 1))
        assertEquals("21 взнос · по одному в месяц", label("ru-RU", 21))
    }
}
