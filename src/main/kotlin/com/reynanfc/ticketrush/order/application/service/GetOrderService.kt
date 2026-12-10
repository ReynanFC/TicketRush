package com.reynanfc.ticketrush.order.application.service

import com.reynanfc.ticketrush.order.application.port.`in`.usecase.GetOrderUseCase
import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException
import com.reynanfc.ticketrush.order.domain.model.Order
import java.util.UUID

/**
 * Loads one order. No transaction around it (see OrderConfiguration): the repository's findById already reads in its
 * own read-only one. No logs either: a read changes nothing, and the not-found case is logged by the handler.
 */
class GetOrderService(
    private val orderRepository: OrderRepository,
) : GetOrderUseCase {

    override fun get(orderId: UUID): Order {
        val order = orderRepository.findById(orderId)
            ?: throw OrderNotFoundException(orderId)

        return order
    }
}
