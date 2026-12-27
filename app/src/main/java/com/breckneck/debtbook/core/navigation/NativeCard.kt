package com.breckneck.debtbook.core.navigation

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.BubbleColors
import com.yandex.mobile.ads.common.AdBindingResult
import com.yandex.mobile.ads.nativeads.MediaView
import com.yandex.mobile.ads.nativeads.NativeAd
import com.yandex.mobile.ads.nativeads.NativeAdView
import com.yandex.mobile.ads.nativeads.NativeAdViewBinder
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Yandex requires real child Views for all assets and owns their text, links and touch handling. */
internal fun bindNativeCard(context: Context, ad: NativeAd, width: Int, colors: BubbleColors): NativeAdView? {
    val assets = ad.adAssets
    val density = context.resources.displayMetrics.density
    fun dp(value: Int) = (value * density).roundToInt()
    val root = NativeAdView(context)
    val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    root.addView(column, MATCH_PARENT, WRAP_CONTENT)
    fun row() = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        column.addView(this, MATCH_PARENT, WRAP_CONTENT)
    }
    fun LinearLayout.label(size: Float, present: Boolean, weight: Float = 0f) = TextView(context).also {
        it.textSize = size
        it.setTextColor(colors.muted.toArgb())
        it.visibility = if (present) View.VISIBLE else View.GONE
        addView(it, LinearLayout.LayoutParams(if (weight > 0f) 0 else WRAP_CONTENT, WRAP_CONTENT, weight))
    }

    val header = row()
    val sponsored = header.label(12f, assets.sponsored != null, 1f)
    val age = header.label(12f, assets.age != null)
    val feedback = ImageView(context).apply {
        contentDescription = assets.sponsored
        setImageResource(android.R.drawable.ic_menu_more)
        setColorFilter(colors.muted.toArgb())
        setPadding(dp(10), dp(10), dp(10), dp(10))
        header.addView(this, dp(44), dp(44))
    }

    val heading = row()
    val icon = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        visibility = if (assets.icon == null) View.GONE else View.VISIBLE
        heading.addView(this, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(10) })
    }
    val title = heading.label(16f, assets.title != null, 1f).apply {
        typeface = ResourcesCompat.getFont(context, R.font.onest_semibold)
        setTextColor(colors.ink.toArgb())
    }
    val body = column.label(14f, assets.body != null).apply { setPadding(0, dp(4), 0, 0) }
    val media = MediaView(context).apply {
        visibility = if (assets.media == null && assets.image == null) View.GONE else View.VISIBLE
        val ratio = assets.media?.aspectRatio?.takeIf { it > 0 } ?: (16f / 9f)
        val height = (width / ratio).roundToInt().coerceIn(dp(160), dp(300))
        column.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, height).apply { topMargin = dp(10) })
    }
    val details = row()
    val domain = details.label(13f, assets.domain != null, 1f)
    val price = details.label(13f, assets.price != null)
    details.setPadding(0, dp(6), 0, dp(6))
    val action = column.label(14f, assets.callToAction != null).apply {
        layoutParams.width = MATCH_PARENT
        gravity = Gravity.CENTER
        minimumHeight = dp(48)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        setTextColor(colors.onAction.toArgb())
        background = GradientDrawable().apply {
            setColor(colors.action.toArgb())
            cornerRadius = dp(24).toFloat()
        }
    }
    val warning = column.label(12f, assets.warning != null).apply {
        layoutParams.width = MATCH_PARENT
        gravity = Gravity.CENTER
    }

    val binder = NativeAdViewBinder.Builder(root)
        .setSponsoredView(sponsored).setAgeView(age).setFeedbackView(feedback)
        .setTitleView(title).setIconView(icon).setBodyView(body).setMediaView(media)
        .setDomainView(domain).setPriceView(price).setCallToActionView(action)
        .setWarningView(warning).build()
    if (ad.bindNativeAd(binder) !is AdBindingResult.Success) return null

    fun measure() = root.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
    )
    measure()
    assets.warning?.let {
        // Reserve the specified fraction of the final area, including the warning itself.
        val area = it.minimumRequiredArea
        val fraction = (if (area > 1f) area / 100f else area).coerceAtLeast(0.1f)
        if (fraction >= 1f) return null
        warning.minimumHeight = ceil((root.measuredHeight - warning.measuredHeight) * fraction / (1 - fraction)).toInt()
        measure()
    }
    return root
}
