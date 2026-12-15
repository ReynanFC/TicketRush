package com.reynanfc.ticketrush.order.application.port.`in`.usecase

import com.reynanfc.ticketrush.order.domain.model.Order
import java.util.UUID

interface GetOrderUseCase {

    /**
     * The order as it is now. Read only: the buyer polls it to see the expiration, for example.
     *
     * @throws com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException if there is no order [orderId]
     */
    fun get(orderId: UUID): Order
}
