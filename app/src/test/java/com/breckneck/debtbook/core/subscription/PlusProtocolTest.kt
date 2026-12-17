package com.breckneck.debtbook.core.subscription

import org.junit.Assert.*
import org.junit.Test

class PlusProtocolTest {
    private val lease = PlusLease(60_000, 60_000 + 3 * DAY_MS, 600_000, 2_000)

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
}
