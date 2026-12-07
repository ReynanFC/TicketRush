package com.reynanfc.ticketrush.catalog.api.query

import java.util.UUID

/**
 * What another module needs to know about a lot to sell it (ADR 0006, section 4). Public contract of the catalog.
 *
 * Only plain data, never domain classes: the order copies the price into its OrderItem.
 *
 * @property onSale whether the lot can be bought at the moment of the query: the event is PUBLISHED and the
 * moment is inside the lot's sales window. The catalog decides it with its own rules (Event.isPublished and
 * Lot.isOnSaleAt), so no other module repeats them; the caller only decides what to do when it is false.
 */
data class PurchasableLot(
    val lotId: UUID,
    val sectorId: UUID,
    val eventId: UUID,
    val priceCents: Long,
    val onSale: Boolean,
)
