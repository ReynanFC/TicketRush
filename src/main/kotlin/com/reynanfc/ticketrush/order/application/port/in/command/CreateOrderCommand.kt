package com.reynanfc.ticketrush.order.application.port.`in`.command

import java.util.UUID

/**
 * What the buyer asks for: which lots and how many of each. Prices and the event come from the catalog,
 * never from the request, so a client cannot choose its own price.
 *
 * @property userId comes in the body until the identity-service exists (ADR 0006).
 */
data class CreateOrderCommand(
    val userId: UUID,
    val idempotencyKey: UUID,
    val items: List<Item>,
) {
    data class Item(
        val lotId: UUID,
        val quantity: Int,
    )
}
