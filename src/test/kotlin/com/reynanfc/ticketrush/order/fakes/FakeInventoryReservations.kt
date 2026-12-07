package com.reynanfc.ticketrush.order.fakes

import com.reynanfc.ticketrush.inventory.api.InventoryReservations
import com.reynanfc.ticketrush.inventory.api.StockUnavailableException
import java.util.UUID

/**
 * Fake of the inventory's public facade. Every lot has [DEFAULT_AVAILABLE] tickets unless the test sets another
 * amount. reserve() is all or nothing, like the real one.
 */
class FakeInventoryReservations : InventoryReservations {

    private val available = mutableMapOf<UUID, Int>()

    /** Test-only: what each order reserved. */
    val reserved = mutableMapOf<UUID, List<InventoryReservations.Item>>()

    fun setAvailable(lotId: UUID, tickets: Int) {
        available[lotId] = tickets
    }

    override fun reserve(orderId: UUID, items: List<InventoryReservations.Item>) {
        items.forEach { item ->
            val left = available.getOrDefault(item.lotId, DEFAULT_AVAILABLE)
            if (item.quantity > left) throw StockUnavailableException(item.lotId, item.quantity, left)
        }
        items.forEach { available[it.lotId] = available.getOrDefault(it.lotId, DEFAULT_AVAILABLE) - it.quantity }
        reserved[orderId] = items
    }

    override fun confirm(orderId: UUID) = Unit

    override fun release(orderId: UUID) = Unit

    companion object {
        const val DEFAULT_AVAILABLE = 100
    }
}
