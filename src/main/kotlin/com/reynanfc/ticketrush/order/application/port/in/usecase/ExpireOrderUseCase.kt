package com.reynanfc.ticketrush.order.application.port.`in`.usecase

import java.util.UUID

interface ExpireOrderUseCase {

    /**
     * Reacts to the inventory's expiration (ADR 0006): moves the order from AwaitingPayment to Expired.
     *
     * Not a buyer command: an order in another state just ignores it (a repeated or late message), with a log and
     * no error. The tickets are already back in the stock, so there is nothing to release.
     *
     * @throws com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException if there is no order [orderId]
     */
    fun expire(orderId: UUID)
}
