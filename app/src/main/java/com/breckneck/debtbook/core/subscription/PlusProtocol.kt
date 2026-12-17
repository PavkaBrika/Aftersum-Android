package com.breckneck.debtbook.core.subscription

import com.breckneck.debtbook.settings.ads.TransferOptions
import com.breckneck.debtbook.settings.ads.readTransferOptions
import java.net.URI
import java.net.URLDecoder
import java.util.UUID
import org.json.JSONObject

internal const val PLUS_TERMS = "plus-1"
internal const val PLUS_OFFER = "https://pavkabrika.github.io/Aftersum-Android/offer.html#plus"
internal const val DAY_MS = 86_400_000L

internal enum class PlusPlan(val id: String) {
    MONTH("month"), YEAR("year");

    companion object {
        fun read(value: String) = entries.single { it.id == value }
    }
}

internal data class PlusOrder(
    val number: String,
    val plan: PlusPlan,
    val price: Int,
    val automatic: Boolean,
    val recurring: Boolean,
)

internal data class PlusStatus(
    val now: Long,
    val validUntil: Long,
    val state: String,
    val plan: PlusPlan?,
    val lastInvoice: String?,
    val renewing: Boolean,
    val renewalPlan: PlusPlan?,
    val renewalPrice: Int?,
    val pending: PlusOrder?,
    val prices: Map<PlusPlan, Int>,
    val recurringAllowed: Boolean,
    val problem: String?,
    val blocked: Boolean,
    val transfer: TransferOptions?,
) {
    val active get() = state == "active" && !blocked
    val codeReplaced get() = problem == "code_replaced"
    val canBuy get() = !codeReplaced && prices.isNotEmpty() && !blocked && !renewing && pending?.automatic != true
}

internal data class UpcomingCharge(val time: Long, val price: Int)

/** Shown only for a verified, still active mandate in the last 72 hours. */
internal fun PlusStatus.upcomingCharge(): UpcomingCharge? {
    if (!active || !renewing || pending != null || problem != null || renewalPrice == null) return null
    if (validUntil - now !in 1L..3 * DAY_MS) return null
    return UpcomingCharge(validUntil, renewalPrice)
}

internal data class PlusResponse(val status: PlusStatus, val checkout: String? = null)
internal data class PlusOffer(val plan: PlusPlan, val price: Int, val recurring: Boolean)

internal fun randomKey() = UUID.randomUUID().toString().replace("-", "")
internal fun parseCode(input: String): String? =
    input.trim().replace("-", "").replace(" ", "").lowercase().takeIf { it.matches(Regex("[0-9a-f]{32}")) }

internal fun String.displayCode() = chunked(8).joinToString("-")

/** Bind cached access to both server time and elapsed time. Never extend a term
 * by moving the clock backwards. A reboot can only shorten the offline lease. */
internal data class PlusLease(
    val serverTime: Long,
    val validUntil: Long,
    val wallTime: Long,
    val elapsed: Long,
) {
    fun remaining(wallNow: Long, elapsedNow: Long): Long {
        if (wallNow < wallTime - 60_000L || serverTime <= 0L || validUntil <= serverTime) return 0
        val passed = maxOf(0, wallNow - wallTime, elapsedNow - elapsed)
        return (minOf(7 * DAY_MS, validUntil - serverTime) - passed).coerceAtLeast(0)
    }
}

private val invoice = Regex("[1-9][0-9]{0,15}")
private fun JSONObject.money(key: String) = (get(key) as Int).also { require(it in 1..100_000_000) }
private fun JSONObject.invoice(key: String) = getString(key).also { require(invoice.matches(it)) }
private fun JSONObject.instant(key: String): Long {
    val value = get(key)
    require(value is Int || value is Long)
    return (value as Number).toLong().also { require(it in 0..253402300799L) } * 1000
}

internal fun readPlusResponse(body: JSONObject, test: Boolean, offer: PlusOffer? = null): PlusResponse {
    require(body.getString("mode") == if (test) "test" else "live")
    val now = body.instant("now")
    val until = body.instant("validUntil")
    val state = body.getString("state")
    require(now > 0 && state in setOf("active", "available", "expired", "refunded"))
    require((state == "active") == (until > now))
    require((state == "active" || state == "expired") == (until > 0))
    val renewal = body.get("renewing") as Boolean
    val plan = if (until > 0) PlusPlan.read(body.getString("plan")) else null
    val last = if (until > 0) body.invoice("orderNumber") else null
    require(!renewal || last != null)
    val pending = body.optJSONObject("pending")?.let {
        PlusOrder(it.invoice("number"), PlusPlan.read(it.getString("plan")), it.money("price"),
            it.get("automatic") as Boolean, it.get("recurring") as Boolean)
    }
    val access = body.getJSONObject("deviceAccess")
    val accessState = access.getString("state")
    require(accessState in setOf("allowed", "moved", "device_limit"))
    val transfer = if (accessState == "device_limit") readTransferOptions(access) else null
    val sales = body.getString("sales")
    val available = sales in setOf("prepaid", "recurring") && body.optString("terms") == PLUS_TERMS
    val prices = if (available) PlusPlan.entries.associateWith { body.getJSONObject("prices").money(it.id) }
        else emptyMap()
    val problem = body.optString("problem").takeIf { it.isNotBlank() }
    val checkout = if (body.has("checkoutUrl")) {
        require(offer != null && pending != null && problem == null && !pending.automatic && !renewal)
        require(accessState == "allowed")
        require(offer == PlusOffer(pending.plan, pending.price, pending.recurring))
        require(prices[offer.plan] == offer.price && (!offer.recurring || sales == "recurring"))
        body.getString("checkoutUrl").also { checkPlusUrl(it, pending, test) }
    } else null
    return PlusResponse(PlusStatus(now, until, state, plan, last, renewal,
        if (renewal) PlusPlan.read(body.getString("renewalPlan")) else null,
        if (renewal) body.money("renewalPrice") else null,
        pending, prices, sales == "recurring" && available, problem, accessState != "allowed", transfer), checkout)
}

internal fun checkPlusUrl(url: String, order: PlusOrder, test: Boolean) {
    val uri = URI.create(url)
    require(uri.scheme == "https" && uri.rawAuthority == "auth.robokassa.ru" &&
        uri.rawPath == "/Merchant/Index.aspx" && uri.rawFragment == null)
    // Reject aliases, duplicate and encoded keys. A second amount or a
    // case-variant Recurring flag could be read differently by the gateway.
    val expected = mutableSetOf("MerchantLogin", "InvId", "OutSum", "Description", "Culture",
        "Receipt", "SignatureValue", "ExpirationDate")
    if (test) expected += "IsTest"
    if (order.recurring) expected += "Recurring"
    val params = requireNotNull(uri.rawQuery).split('&').associate { entry ->
        val key = entry.substringBefore('=')
        require(expected.remove(key))
        val value = URLDecoder.decode(entry.substringAfter('=', ""), "UTF-8")
        require(value.isNotBlank())
        key to value
    }
    require(expected.isEmpty())
    require(!test || params["IsTest"] == "1")
    require(!order.recurring || params["Recurring"] == "true")
    require(params["InvId"] == order.number && !order.automatic)
    require(params["OutSum"] == order.price.toBigDecimal().movePointLeft(2).toPlainString())
    require(params.getValue("MerchantLogin").matches(Regex("[A-Za-z0-9_.-]+")))
    require(params.getValue("SignatureValue").matches(Regex("[0-9a-fA-F]{32,128}")))
}
