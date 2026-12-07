package com.reynanfc.ticketrush.catalog.api.query

import java.time.Instant
import java.util.UUID

/**
 * What another module needs to know about a lot to sell it (ADR 0006, section 4). Public contract of the catalog.
 *
 * Only plain data, never domain classes: the order copies the price into its OrderItem, and decides with
 * [eventPublished] and the sales window whether the lot can be bought now (#34).
 *
 * @property eventPublished true only when the event is PUBLISHED. A Boolean, not the catalog's EventStatus:
 * that enum is internal to the catalog, and the order only needs to know whether the event is on sale.
 * @property salesStartsAt first instant the lot can be bought (inclusive).
 * @property salesEndsAt instant the lot stops being sold (exclusive), like `Lot.isOnSaleAt`.
 */
data class PurchasableLot(
    val lotId: UUID,
    val sectorId: UUID,
    val eventId: UUID,
    val eventPublished: Boolean,
    val priceCents: Long,
    val salesStartsAt: Instant,
    val salesEndsAt: Instant,
)
