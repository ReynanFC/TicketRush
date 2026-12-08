package com.reynanfc.ticketrush.order.application.service

import com.reynanfc.ticketrush.order.application.port.`in`.usecase.ExpireOrderUseCase
import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * load → apply(ReservationsExpired) → run the actions (none today) → save.
 *
 * The difference from pay and cancel is what an ignored event means: here it is a normal, harmless case
 * (see [com.reynanfc.ticketrush.order.domain.state.Transition.ignored]), so it is logged, never thrown.
 *
 * Runs in a **new** transaction opened by the bean (see OrderConfiguration), because the listener that calls it
 * runs after the inventory's transaction committed.
 */
class ExpireOrderService(
    private val orderRepository: OrderRepository,
    private val orderActionExecutor: OrderActionExecutor,
) : ExpireOrderUseCase {

    override fun expire(orderId: UUID) {
        log.debug("Expiring order: orderId={}", orderId)

        val order = orderRepository.findById(orderId) ?: throw OrderNotFoundException(orderId)

        val transition = order.apply(OrderEvent.ReservationsExpired)
        if (transition.ignored) {
            log.debug("Expiration ignored: orderId={}, state={}", orderId, order.state)
            return
        }

        orderActionExecutor.execute(orderId, transition.actions)
        orderRepository.save(order)

        log.info("Order expired: orderId={}, userId={}", order.id, order.userId)
    }

    companion object {
        private val log = LoggerFactory.getLogger(ExpireOrderService::class.java)
    }
}
