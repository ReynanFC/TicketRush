package com.reynanfc.ticketrush.order.adapter.out.persistence.entity

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import java.util.UUID

/**
 * One row of the `order_items` table (V4).
 *
 * `@Embeddable`, so there is no `@Id`: the row belongs to its order, and `order_id` is filled in by
 * [OrderEntity.items]. The primary key is (order_id, sector_id), the "each sector once" rule of ADR 0005.
 */
@Embeddable
class OrderItemEmbeddable(
    @Column(name = "sector_id", nullable = false)
    var sectorId: UUID,

    @Column(name = "lot_id", nullable = false)
    var lotId: UUID,

    @Column(nullable = false)
    var quantity: Int,

    @Column(name = "unit_price_cents", nullable = false)
    var unitPriceCents: Long,
)
