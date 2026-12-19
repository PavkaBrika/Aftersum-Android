package com.breckneck.debtbook.settings.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PurchaseDeviceTest {
    @Test fun `same Android profile keeps the server identifier across releases`() {
        val hash = purchaseDeviceHash("0123456789abcdef")
        assertEquals("8104b5a09cf7da3dbebde39cffe69790c5a3c72487974aba6029c0b815287cab", hash)
        assertNotEquals(hash, purchaseDeviceHash("0123456789abcdee"))
        assertNotEquals(hash, purchaseDeviceHash("0123456789abcdef", DeviceProduct.PLUS))
    }

    @Test fun `local transfer time never promises access too early`() {
        assertEquals(120_000L, nextTransferMinute(120_000L))
        assertEquals(180_000L, nextTransferMinute(121_000L))
        assertEquals(180_000L, nextTransferMinute(179_000L))
    }
}
