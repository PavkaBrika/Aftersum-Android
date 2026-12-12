package com.breckneck.debtbook.core.subscription

import kotlinx.coroutines.flow.StateFlow

/** Access to subscription features, independent of the one-time ad removal purchase. */
internal interface SubscriptionAccess {
    val isActive: StateFlow<Boolean>
}
