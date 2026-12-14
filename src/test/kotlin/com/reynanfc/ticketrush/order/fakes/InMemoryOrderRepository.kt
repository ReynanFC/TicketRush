package com.reynanfc.ticketrush.order.fakes

import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.domain.exception.ConcurrentOrderUpdateException
import com.reynanfc.ticketrush.order.domain.exception.DuplicateIdempotencyKeyException
import com.reynanfc.ticketrush.order.domain.model.Order
import java.util.UUID

/**
 * Fake adapter for the [OrderRepository] port: keeps orders in memory, no database.
 * Stores a copy, so a test only sees a change after save() (the issue #8 lesson).
 * Enforces "one order per (userId, idempotencyKey)" like the unique constraint of V6.
 */
class InMemoryOrderRepository : OrderRepository {

    private val orders = mutableMapOf<UUID, Order>()

    private var conflictOnNextSave = false

    private var twinWinningNextSave: Order? = null

    /** Test-only: the next save fails as if another request had changed the order first. */
    fun failNextSaveWithConflict() {
        conflictOnNextSave = true
    }

    /**
     * Test-only: the next save loses the race to [twin], as if the twin request had committed between this
     * request's findByUserIdAndIdempotencyKey (which saw nothing) and its save. The twin is stored, then the save
     * fails on the key, like the unique constraint does.
     */
    fun letTwinWinNextSave(twin: Order) {
        twinWinningNextSave = twin
    }

    override fun save(order: Order) {
        if (conflictOnNextSave) {
            conflictOnNextSave = false
            throw ConcurrentOrderUpdateException(order.id)
        }
        twinWinningNextSave?.let { twin ->
            twinWinningNextSave = null
            orders[twin.id] = twin.copy()
        }

        val sameKey = orders.values.any {
            it.id != order.id && it.userId == order.userId && it.idempotencyKey == order.idempotencyKey
        }
        if (sameKey) throw DuplicateIdempotencyKeyException(order.userId, order.idempotencyKey)

        orders[order.id] = order.copy()
    }

    override fun findById(id: UUID): Order? = orders[id]?.copy()

    override fun findByUserIdAndIdempotencyKey(userId: UUID, idempotencyKey: UUID): Order? =
        orders.values.firstOrNull { it.userId == userId && it.idempotencyKey == idempotencyKey }?.copy()

    /** Test-only helper, not part of the port. */
    fun count(): Int = orders.size

    private fun Order.copy() = Order.restore(id, idempotencyKey, userId, eventId, items, state, version ?: 0)
}
