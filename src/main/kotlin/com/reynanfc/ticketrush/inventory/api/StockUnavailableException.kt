package com.reynanfc.ticketrush.inventory.api

import java.util.UUID

/**
 * A lot did not have enough tickets for the order. Public twin of the internal InsufficientStockException:
 * other modules cannot import the inventory's domain exceptions (ADR 0003).
 */
class StockUnavailableException(
    val lotId: UUID,
    val requested: Int,
    val available: Int,
    cause: Throwable? = null,
) : RuntimeException("Lot $lotId has $available tickets available, but $requested were requested", cause)
