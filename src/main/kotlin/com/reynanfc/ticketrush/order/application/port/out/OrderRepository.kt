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
     * @throws org.springframework.dao.OptimisticLockingFailureException if the order changed since it was read
     */
    fun save(order: Order)

    fun findById(id: UUID): Order?
}
