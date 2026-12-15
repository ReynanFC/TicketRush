package com.reynanfc.ticketrush.order.fakes

import com.reynanfc.ticketrush.inventory.api.InventoryReservations
import com.reynanfc.ticketrush.inventory.api.ReservationsNotConfirmableException
import com.reynanfc.ticketrush.inventory.api.StockUnavailableException
import java.util.UUID

/**
 * Fake of the inventory's public facade. Every lot has [DEFAULT_AVAILABLE] tickets unless the test sets another
 * amount. reserve() is all or nothing, like the real one. confirm() fails for an order the test marked with
 * [expire], like the real one after the inventory's clock ran out.
 */
class FakeInventoryReservations : InventoryReservations {

    private val available = mutableMapOf<UUID, Int>()

    /** Test-only: what each order reserved. */
    val reserved = mutableMapOf<UUID, List<InventoryReservations.Item>>()

    /** Test-only: the orders whose reservations were confirmed or released, in call order. */
    val confirmed = mutableListOf<UUID>()
    val released = mutableListOf<UUID>()

    private val expired = mutableSetOf<UUID>()

    /** Test-only: the inventory expired the reservations of [orderId], so confirm() refuses them. */
    fun expire(orderId: UUID) {
        expired += orderId
    }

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

    override fun confirm(orderId: UUID) {
        if (orderId in expired) throw ReservationsNotConfirmableException(orderId)
        confirmed += orderId
    }

    override fun release(orderId: UUID) {
        released += orderId
    }

    companion object {
        const val DEFAULT_AVAILABLE = 100
    }
}
