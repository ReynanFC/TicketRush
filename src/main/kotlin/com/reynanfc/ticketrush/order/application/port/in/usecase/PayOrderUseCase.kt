package com.reynanfc.ticketrush.order.application.port.`in`.usecase

import com.reynanfc.ticketrush.order.domain.model.Order
import java.util.UUID

interface PayOrderUseCase {

    /**
     * Fake payment (ADR 0006): moves the order from AwaitingPayment to Paid and sells its held tickets.
     * Returns the saved order.
     *
     * @throws com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException if there is no order [orderId]
     * @throws com.reynanfc.ticketrush.order.domain.exception.OrderTransitionNotAllowedException if the order is
     * not AwaitingPayment
     * @throws com.reynanfc.ticketrush.order.domain.exception.PaymentTooLateException if the inventory already
     * expired or released the reservations (the reservation is the arbiter, ADR 0006)
     */
    fun pay(orderId: UUID): Order
}
