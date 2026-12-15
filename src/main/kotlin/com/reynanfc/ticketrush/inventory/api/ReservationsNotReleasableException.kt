package com.reynanfc.ticketrush.inventory.api

import java.util.UUID

/**
 * The order's reservations can no longer be given back: one of them was already sold (CONFIRMED).
 * Public twin of the internal InvalidReservationTransitionException, like [ReservationsNotConfirmableException].
 *
 * The order saves its new state before calling release (#37), so a cancel never reaches a sold reservation;
 * this keeps an internal exception from crossing `inventory.api` if that ever changes (ADR 0003).
 */
class ReservationsNotReleasableException(
    val orderId: UUID,
    cause: Throwable? = null,
) : RuntimeException("The reservations of order $orderId were already sold and cannot be released", cause)
