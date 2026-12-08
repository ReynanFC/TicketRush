package com.reynanfc.ticketrush.order.application.service

import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CancelOrderUseCase
import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException
import com.reynanfc.ticketrush.order.domain.exception.OrderTransitionNotAllowedException
import com.reynanfc.ticketrush.order.domain.model.Order
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * Cancellation by the buyer: load → apply(CancelRequested) → run the actions (release) → save.
 *
 * Runs inside one transaction opened by the bean (see OrderConfiguration).
 */
class CancelOrderService(
    private val orderRepository: OrderRepository,
    private val orderActionExecutor: OrderActionExecutor,
) : CancelOrderUseCase {

    override fun cancel(orderId: UUID): Order {
        log.debug("Cancelling order: orderId={}", orderId)

        val order = orderRepository.findById(orderId) ?: throw OrderNotFoundException(orderId)

        val transition = order.apply(OrderEvent.CancelRequested)
        if (transition.ignored) {
            throw OrderTransitionNotAllowedException(orderId, order.state, OrderEvent.CancelRequested)
        }

        orderActionExecutor.execute(orderId, transition.actions)
        orderRepository.save(order)

        log.info("Order cancelled: orderId={}, userId={}", order.id, order.userId)

        return order
    }

    companion object {
        private val log = LoggerFactory.getLogger(CancelOrderService::class.java)
    }
}
