package com.reynanfc.ticketrush.order.domain.model

import java.util.UUID

/**
 * Represents a ticket item requested by the buyer, already enriched with catalog data (#32).
 *
 * Used as input for [Order.place].
 *
 * @property eventId Included solely so the order can validate that all items belong to the same event.
 * @property sectorId Identifier of the target sector within the event.
 * @property lotId Identifier of the specific ticket lot.
 * @property quantity Number of tickets requested for this lot.
 * @property unitPriceCents Unit price of a single ticket in cents at the time of placement.
 */
data class PlacedItem(
    val eventId: UUID,
    val sectorId: UUID,
    val lotId: UUID,
    val quantity: Int,
    val unitPriceCents: Long,
) {
    fun toOrderItem(): OrderItem {
        return OrderItem(
            sectorId = sectorId,
            lotId = lotId,
            quantity = quantity,
            unitPriceCents = unitPriceCents,
            )
    }
}
