package com.reynanfc.ticketrush.inventory.api

import java.util.UUID

/**
 * The order's reservations can no longer be sold: one of them expired or was released before the confirmation.
 * This is the "pay x expire" race of ADR 0006; the order decides what to do (#35, #37).
 */
class ReservationsNotConfirmableException(
    val orderId: UUID,
    cause: Throwable? = null,
) : RuntimeException("The reservations of order $orderId can no longer be confirmed", cause)
