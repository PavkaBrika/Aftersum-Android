package com.breckneck.debtbook.reminders

import org.junit.Assert.assertEquals
import org.junit.Test

class DeliveryAttemptTest {
    @Test fun isolateClaimAndNotificationFailuresWithoutReplayingOrBlockingTomorrow() {
        val claimed = mutableSetOf<String>()
        val notified = mutableListOf<String>()
        val published = mutableListOf<String>()
        val errors = mutableListOf<String>()
        for (key in listOf("disk", "throw", "notify", "other", "notify", "other", "tomorrow")) {
            val success = attemptDelivery(
                claim = { check(key != "throw"); key != "disk" && claimed.add(key) },
                notify = { notified.add(key); check(key != "notify") },
                failure = { errors.add(key) },
            )
            if (success) published.add(key)
        }
        assertEquals(listOf("throw", "notify"), errors)
        assertEquals(listOf("notify", "other", "tomorrow"), notified)
        assertEquals(listOf("other", "tomorrow"), published)
    }
}
