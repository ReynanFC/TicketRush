package com.reynanfc.ticketrush.order.domain.state

/**
 * Something that happened to the order. Written in the past tense: a fact, not a request.
 * Sealed to represent a closed set of domain facts that drive [OrderState] transitions (ADR 0006).
 */
sealed interface OrderEvent {

    /** The inventory held the tickets for every item in the order. */
    data object StockReserved : OrderEvent

    /** The inventory did not have enough available tickets. */
    data object StockRejected : OrderEvent

    /** The buyer completed payment (simulated until the payment-service exists). */
    data object PaymentConfirmed : OrderEvent

    /** The buyer gave up and requested cancellation before paying. */
    data object CancelRequested : OrderEvent

    /** The inventory clock expired the reservations (ADR 0006): the tickets are already back in stock. */
    data object ReservationsExpired : OrderEvent
}