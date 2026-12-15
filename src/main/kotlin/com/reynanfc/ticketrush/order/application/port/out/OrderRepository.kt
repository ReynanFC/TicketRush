package com.reynanfc.ticketrush.order.application.port.out

import com.reynanfc.ticketrush.order.domain.model.Order
import java.util.UUID

/**
 * Output port: how the order's use cases save and load an [Order]. The JPA adapter implements it.
 */
interface OrderRepository {

    /**
     * Saves a new order or the new state of an existing one.
     *
     * Sends the change to the database right away, so in a transaction the order's row stays locked until it ends.
     *
     * @throws com.reynanfc.ticketrush.order.domain.exception.ConcurrentOrderUpdateException if the order changed
     * since it was read
     * @throws com.reynanfc.ticketrush.order.domain.exception.DuplicateIdempotencyKeyException if the buyer already
     * has another order with the same Idempotency-Key (a twin request saved it first, #39)
     */
    fun save(order: Order)

    fun findById(id: UUID): Order?

    /**
     * The buyer's order created with this Idempotency-Key, or null if there is none (#39).
     *
     * Null is the normal answer for a first request, not an error: the caller goes on and creates the order.
     */
    fun findByUserIdAndIdempotencyKey(userId: UUID, idempotencyKey: UUID): Order?
}
