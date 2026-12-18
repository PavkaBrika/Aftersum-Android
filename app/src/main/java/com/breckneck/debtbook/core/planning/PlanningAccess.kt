package com.breckneck.debtbook.core.planning

import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Shared by the ledger, overview and transactional checks. Grants no ad-removal rights. */
internal class PlanningAccess(val unrestricted: StateFlow<Boolean>) {
    companion object {
        fun resolve(plusEnabled: Boolean, subscription: () -> SubscriptionAccess) =
            PlanningAccess(if (plusEnabled) subscription().isActive else MutableStateFlow(true).asStateFlow())
    }
}
