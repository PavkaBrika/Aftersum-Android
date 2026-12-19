package com.breckneck.debtbook.core.subscription

import org.junit.Assert.*
import org.junit.Test

class PlusProtocolTest {
    private val lease = PlusLease(60_000, 60_000 + 3 * DAY_MS, 600_000, 2_000)

    @Test fun reminderUsesTheVerifiedRenewalPriceAndNeverShowsForExpiredOrCancelledPlans() {
        val now = 1800000000000L
        val due = PlusStatus(now, now + 3 * DAY_MS, "active", PlusPlan.MONTH, "21", true,
            PlusPlan.MONTH, 9900, null, emptyMap(), false, null, false, null)
        assertEquals(UpcomingCharge(due.validUntil, 9900), due.upcomingCharge())
        assertNull(due.copy(renewing = false).upcomingCharge())
        assertNull(due.copy(validUntil = now + 3 * DAY_MS + 1).upcomingCharge())
        assertNull(due.copy(validUntil = now).upcomingCharge())
        assertNull(due.copy(state = "expired").upcomingCharge())
        assertNull(due.copy(pending = order.copy(automatic = true)).upcomingCharge())
        assertNull(due.copy(blocked = true).upcomingCharge())
        assertNull(due.copy(problem = "code_replaced").upcomingCharge())
    }

    @Test fun renewalDoesNotDependOnTheUsersTimezoneOrWallClockOffset() {
        assertEquals(3 * DAY_MS, lease.remaining(600_000, 2_000))
        assertEquals(2 * DAY_MS, lease.remaining(600_000 + DAY_MS, 0))
        assertEquals(0, lease.remaining(600_000 + 3 * DAY_MS, 0))
        assertEquals(0, lease.copy(validUntil = 59_999).remaining(600_000, 2_000))
    }

    @Test fun rollingBackTheClockDoesNotExtendOfflineAccess() {
        assertEquals(0, lease.remaining(510_000, 3_000))
        assertEquals(DAY_MS, lease.remaining(600_000, 2_000 + 2 * DAY_MS))
        assertEquals(0, lease.remaining(600_001, 2_000 + 4 * DAY_MS))
    }

    @Test fun offlineLeaseCanNeverExceedOneWeekOrThePaidPeriod() {
        val annual = lease.copy(validUntil = lease.serverTime + 365 * DAY_MS)
        assertEquals(7 * DAY_MS, annual.remaining(600_000, 2_000))
        assertEquals(1, annual.remaining(600_000 + 7 * DAY_MS - 1, 0))
        assertEquals(0, annual.remaining(600_000 + 7 * DAY_MS, 0))
        assertEquals(1, lease.remaining(600_000 + 3 * DAY_MS - 1, 2_000))
    }

    @Test fun aCodeRoundTripsWithWhitespaceOrDashesButRejectsOtherData() {
        val code = randomKey()
        assertEquals(32, code.length)
        assertEquals(code, parseCode("  " + code.displayCode().uppercase() + "\n"))
        assertEquals(code, parseCode(code.displayCode().replace("-", " ")))
        assertNull(parseCode(code + "x"))
        assertNull(parseCode(code.dropLast(1)))
        assertNull(parseCode("z".repeat(32)))
        assertNull(parseCode("0".repeat(16) + "\n" + "0".repeat(16)))
        assertNotEquals(code, randomKey())
    }

    private val checkout = "https://auth.robokassa.ru/Merchant/Index.aspx?MerchantLogin=fixture" +
        "&InvId=23&OutSum=99.00&Description=Plus&Culture=ru&Receipt=%257B%257D" +
        "&SignatureValue=" + "a".repeat(32) + "&ExpirationDate=2028-04-04T13%3A15"
    private val order = PlusOrder("23", PlusPlan.MONTH, 9900, false, false)

    @Test fun onlyAConfirmedOfferCanOpenTheOfficialCheckout() {
        checkPlusUrl(checkout, order, false)
        checkPlusUrl("$checkout&IsTest=1", order, true)
        val automatic = order.copy(recurring = true)
        checkPlusUrl("$checkout&Recurring=true", automatic, false)
        checkPlusUrl("$checkout&Recurring=true&IsTest=1", automatic, true)
        assertThrows(IllegalArgumentException::class.java) { checkPlusUrl(checkout, automatic, false) }
        assertThrows(IllegalArgumentException::class.java) { checkPlusUrl(checkout, order, true) }
        assertThrows(IllegalArgumentException::class.java) { checkPlusUrl(checkout, order.copy(automatic = true), false) }
    }

    @Test fun aRedirectOrConflictingPriceModeOrRenewalNeverReachesTheBrowser() {
        for (invalid in listOf(
            checkout.replace("https:", "http:"),
            checkout.replace(".ru/", ".ru.example.org/"),
            checkout.replace(".ru/", ".ru@other.example/"),
            checkout.replace("Index.aspx", "Recurring"),
            checkout.replace("InvId=23", "InvId=31"),
            checkout.replace("99.00", "1.00"),
            checkout.replace("SignatureValue", "missing"),
            "$checkout&OutSum=99.00", "$checkout&IsTest=1", "$checkout&Recurring=true",
            "$checkout&recurring=true", "$checkout&%52ecurring=true", "$checkout&PreviousInvoiceID=1",
            "$checkout&InvoiceID=1", "$checkout&ResultURL=https://example.com", "$checkout#fragment",
        )) assertThrows(IllegalArgumentException::class.java) { checkPlusUrl(invalid, order, false) }
    }
}
