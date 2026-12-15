package com.reynanfc.ticketrush.order.domain.exception

import java.util.UUID

/**
 * The buyer paid, but the inventory had already expired or released the order's reservations: the tickets are
 * back in the stock and cannot be sold to this order anymore. This is the "pay x expire" race of ADR 0006.
 *
 * Nothing is saved: the order stays AwaitingPayment until the inventory's ReservationsExpired reaches it (#36).
 */
class PaymentTooLateException(
    val orderId: UUID,
    cause: Throwable? = null,
) : OrderException("The reservations of order $orderId expired before the payment", cause)
