package com.reynanfc.ticketrush.order.application.port.`in`.usecase

import com.reynanfc.ticketrush.order.application.port.`in`.command.CreateOrderCommand
import com.reynanfc.ticketrush.order.domain.model.Order

interface CreateOrderUseCase {

    /**
     * Places the order and holds its tickets. Returns the saved order: AwaitingPayment, or Rejected when a lot
     * did not have enough tickets.
     *
     * @throws com.reynanfc.ticketrush.order.domain.exception.UnknownLotsException if a lot is not in the catalog
     * @throws com.reynanfc.ticketrush.order.domain.exception.LotNotOnSaleException if a lot cannot be bought now
     * @throws com.reynanfc.ticketrush.order.domain.exception.OrderException for the rules of ADR 0005
     */
    fun create(command: CreateOrderCommand): Order
}
