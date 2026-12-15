package com.reynanfc.ticketrush.order.domain.model

import java.util.UUID

/**
 * Represents a single ticket lot within an order.
 *
 * The price is copied (snapshotted) from the catalog when the order is placed:
 * if the organizer changes the lot price later, the order preserves the exact amount sold.
 *
 * @property sectorId Identifier of the sector within the event.
 * @property lotId Identifier of the specific ticket lot.
 * @property quantity Number of tickets purchased for this lot (must be positive).
 * @property unitPriceCents Unit price in cents at the time the order was placed (must be non-negative).
 */
data class OrderItem(
    val sectorId: UUID,
    val lotId: UUID,
    val quantity: Int,
    val unitPriceCents: Long,
) {
    init {
        require(quantity > 0) { "Quantity must be positive" }
        require(unitPriceCents >= 0) { "Unit price cannot be negative" }
    }

    val totalCents: Long
        get() = unitPriceCents * quantity
}
