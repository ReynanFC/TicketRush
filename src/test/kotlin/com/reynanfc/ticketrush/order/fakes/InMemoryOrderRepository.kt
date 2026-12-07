package com.reynanfc.ticketrush.order.fakes

import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.domain.model.Order
import java.util.UUID

/**
 * Fake adapter for the [OrderRepository] port: keeps orders in memory, no database.
 * Stores a copy, so a test only sees a change after save() (the issue #8 lesson).
 */
class InMemoryOrderRepository : OrderRepository {

    private val orders = mutableMapOf<UUID, Order>()

    override fun save(order: Order) {
        orders[order.id] = order.copy()
    }

    override fun findById(id: UUID): Order? = orders[id]?.copy()

    /** Test-only helper, not part of the port. */
    fun count(): Int = orders.size

    private fun Order.copy() = Order.restore(id, userId, eventId, items, state, version ?: 0)
}
