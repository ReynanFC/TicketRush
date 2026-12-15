package com.reynanfc.ticketrush.order.application.service

import com.reynanfc.ticketrush.inventory.api.ReservationsNotConfirmableException
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.PayOrderUseCase
import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException
import com.reynanfc.ticketrush.order.domain.exception.OrderTransitionNotAllowedException
import com.reynanfc.ticketrush.order.domain.exception.PaymentTooLateException
import com.reynanfc.ticketrush.order.domain.model.Order
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * Fake payment: load → apply(PaymentConfirmed) → save → run the actions (confirm).
 *
 * Saved **before** the inventory is called (#37): the save locks the order's row, so between two buyer commands the
 * order's version decides, and the loser never reaches the reservations.
 *
 * Runs inside one transaction opened by the bean (see OrderConfiguration): if the inventory refuses the confirmation,
 * everything rolls back, the saved Paid included, and the order stays AwaitingPayment.
 */
class PayOrderService(
    private val orderRepository: OrderRepository,
    private val orderActionExecutor: OrderActionExecutor,
) : PayOrderUseCase {

    override fun pay(orderId: UUID): Order {
        log.debug("Paying order: orderId={}", orderId)

        val order = orderRepository.findById(orderId) ?: throw OrderNotFoundException(orderId)

        val transition = order.apply(OrderEvent.PaymentConfirmed)
        if (transition.ignored) {
            throw OrderTransitionNotAllowedException(orderId, order.state, OrderEvent.PaymentConfirmed)
        }

        orderRepository.save(order)
        try {
            orderActionExecutor.execute(orderId, transition.actions)
        } catch (e: ReservationsNotConfirmableException) {
            throw PaymentTooLateException(orderId, e)
        }

        log.info("Order paid: orderId={}, userId={}, totalCents={}", order.id, order.userId, order.totalCents)

        return order
    }

    companion object {
        private val log = LoggerFactory.getLogger(PayOrderService::class.java)
    }
}
