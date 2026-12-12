package com.breckneck.debtbook.reminders

/** A failed notify must not roll back a durable claim or advance the copy rotation. */
internal inline fun attemptDelivery(
    claim: () -> Boolean,
    notify: () -> Unit,
    failure: (Exception) -> Unit,
): Boolean = try {
    if (!claim()) false else {
        notify()
        true
    }
} catch (error: Exception) {
    failure(error)
    false
}
