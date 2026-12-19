package com.breckneck.debtbook.core.planning

import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

class PlanningAccessTest {
    @Test fun freeToolsNeverReadOrChangeTheAccount() {
        val access = PlanningAccess.resolve(plusEnabled = false) { error("Unexpected subscription lookup") }
        assertTrue(access.unrestricted.value)
    }

    @Test fun theIsolatedPreviewStillFollowsTheAccount() {
        val account = object : SubscriptionAccess { override val isActive = MutableStateFlow(false) }
        val access = PlanningAccess.resolve(plusEnabled = true) { account }
        assertFalse(access.unrestricted.value)
        account.isActive.value = true
        assertTrue(access.unrestricted.value)
        account.isActive.value = false
        assertFalse(access.unrestricted.value)
    }
}
