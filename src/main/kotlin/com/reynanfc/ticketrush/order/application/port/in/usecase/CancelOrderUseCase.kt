package com.reynanfc.ticketrush.order.application.port.`in`.usecase

import com.reynanfc.ticketrush.order.domain.model.Order
import java.util.UUID

interface CancelOrderUseCase {

    /**
     * The buyer gives up before paying: moves the order from AwaitingPayment to Cancelled and gives its tickets
     * back to the stock. Returns the saved order.
     *
     * @throws com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException if there is no order [orderId]
     * @throws com.reynanfc.ticketrush.order.domain.exception.OrderTransitionNotAllowedException if the order is
     * not AwaitingPayment
     * @throws com.reynanfc.ticketrush.order.domain.exception.ConcurrentOrderUpdateException if another request
     * changed the order at the same time (#37)
     */
    fun cancel(orderId: UUID): Order
}
