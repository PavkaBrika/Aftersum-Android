package com.breckneck.debtbook.settings.plus

import android.content.res.Resources
import androidx.annotation.StringRes

import com.breckneck.debtbook.R

internal data class StoryCopy(
    val headline: String,
    val detail: String,
    val before: String,
    val result: String,
    val middle: String? = null,
)

internal fun PlusStoryData.copyFor(resources: Resources, item: PlusBenefit): StoryCopy {
    fun text(@StringRes id: Int, vararg amounts: Int): String = if (amounts.isEmpty()) {
        resources.getString(id)
    } else {
        resources.getString(id, *amounts.map(::money).toTypedArray())
    }
    return when (item) {
        PlusBenefit.CHECKS -> StoryCopy(
            text(R.string.plus_story_checks), text(R.string.plus_description_checks),
            text(R.string.plus_before_checks, 2400), text(R.string.plus_after_checks, 10000), text(R.string.plus_midway_checks),
        )
        PlusBenefit.COMPARISON -> StoryCopy(
            text(R.string.plus_story_comparison), text(R.string.plus_description_comparison),
            text(R.string.plus_before_comparison, 1150), text(R.string.plus_after_comparison),
        )
        PlusBenefit.PURCHASE -> StoryCopy(
            text(R.string.plus_story_purchase), text(R.string.plus_description_purchase),
            text(R.string.plus_before_purchase, 1000), text(R.string.plus_after_purchase, 4800),
        )
        PlusBenefit.LIMITS -> StoryCopy(
            text(R.string.plus_story_limits), text(R.string.plus_description_limits),
            text(R.string.plus_before_limits, 1350), text(R.string.plus_after_limits, 160),
        )
        PlusBenefit.ORDERS -> StoryCopy(
            text(R.string.plus_story_orders), text(R.string.plus_description_orders),
            text(R.string.plus_before_orders, 25000), text(R.string.plus_after_orders, 24040),
        )
        PlusBenefit.SPLIT -> StoryCopy(
            text(R.string.plus_story_split), text(R.string.plus_description_split, 10000, 7000, 3000),
            text(R.string.plus_before_split), text(R.string.plus_after_split, 7000, 3000),
        )
        PlusBenefit.WEEKLY -> StoryCopy(
            text(R.string.plus_story_weekly, 1200), text(R.string.plus_description_weekly, 1600, 400),
            text(R.string.plus_before_weekly, 1200), text(R.string.plus_after_weekly, 1600), text(R.string.plus_midway_weekly, 1600),
        )
        PlusBenefit.ADS -> StoryCopy(
            text(R.string.plus_story_ads), text(R.string.plus_description_ads),
            text(R.string.plus_before_ads), text(R.string.plus_after_ads),
        )
        PlusBenefit.DEVICES -> StoryCopy(
            text(R.string.plus_story_devices), text(R.string.plus_description_devices),
            text(R.string.plus_before_devices), text(R.string.plus_after_devices),
        )
        PlusBenefit.OFFLINE -> StoryCopy(
            text(R.string.plus_story_offline), text(R.string.plus_description_offline),
            text(R.string.plus_before_offline), text(R.string.plus_after_offline),
        )
    }
}
