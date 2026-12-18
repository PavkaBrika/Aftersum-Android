package com.breckneck.debtbook.core.subscription

import android.content.Context
import androidx.core.content.edit
import com.breckneck.debtbook.BuildConfig
import java.util.Calendar
import java.util.TimeZone

/** One synthetic purchase history, private to the separate offline demo install.
 * Never opens a browser, charges a card or schedules a renewal. */
internal class DemoPlusBilling(context: Context) : PlusBilling {
    init {
        check(BuildConfig.PLUS_DEMO && BuildConfig.PAYMENTS_URL.isEmpty())
        check(context.packageName.endsWith(".plusdemo"))
    }

    override val origin = "local-plus-demo"
    private val orders = context.getSharedPreferences("plus_demo", Context.MODE_PRIVATE)

    override fun catalog() = PlusStatus(
        now = System.currentTimeMillis(), validUntil = 0, state = "available", plan = null, lastInvoice = null,
        renewing = false, renewalPlan = null, renewalPrice = null, pending = null, prices = demoPrices,
        recurringAllowed = true, problem = null, blocked = false, transfer = null,
    )

    override fun status(code: String, restore: Boolean, replace: String?): PlusStatus {
        val empty = catalog()
        if (orders.getString("code", null) != code) return empty
        val plan = PlusPlan.read(requireNotNull(orders.getString("plan", null)))
        val until = orders.getLong("until", 0L)
        val active = until > empty.now
        val renewing = active && orders.getBoolean("renewing", false)
        return empty.copy(
            validUntil = until, state = if (active) "active" else "expired",
            plan = plan, lastInvoice = orders.getLong("invoice", 0L).toString(),
            renewing = renewing, renewalPlan = if (renewing) plan else null,
            renewalPrice = if (renewing) demoPrices.getValue(plan) else null,
        )
    }

    override suspend fun checkout(code: String, offer: PlusOffer, key: String, source: String): PlusResponse {
        val before = status(code)
        require(before.prices.getValue(offer.plan) == offer.price)
        if (orders.getString("key", null) == key || before.renewing) return PlusResponse(before)
        val next = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = maxOf(before.now, before.validUntil)
            add(Calendar.MONTH, if (offer.plan == PlusPlan.MONTH) 1 else 12)
        }
        orders.edit(commit = true) {
            putString("code", code)
            putString("key", key)
            putString("plan", offer.plan.id)
            putLong("invoice", orders.getLong("invoice", 0L) + 1)
            putLong("until", next.timeInMillis)
            putBoolean("renewing", offer.recurring)
        }
        return PlusResponse(status(code))
    }

    override fun cancel(code: String): PlusStatus {
        if (orders.getString("code", null) == code) orders.edit(commit = true) { putBoolean("renewing", false) }
        return status(code)
    }

    fun showReminder() {
        orders.edit { putLong("until", System.currentTimeMillis() + 2 * DAY_MS) }
    }

    fun expire() {
        orders.edit {
            putLong("until", System.currentTimeMillis() - 1000L)
            putBoolean("renewing", false)
        }
    }
}

internal val demoPrices = mapOf(PlusPlan.MONTH to 9900, PlusPlan.YEAR to 79000)
