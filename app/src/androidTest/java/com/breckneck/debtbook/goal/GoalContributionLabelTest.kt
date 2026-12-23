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

    @Test fun singularNounsCanAlsoDescribeRecurringContributions() {
        assertEquals("1 внесок", label("uk-UA", 1))
        assertEquals("21 внесок · один на місяць", label("uk-UA", 21))
        assertEquals("1 взнос", label("ru-RU", 1))
        assertEquals("21 взнос · по одному в месяц", label("ru-RU", 21))
    }
}
