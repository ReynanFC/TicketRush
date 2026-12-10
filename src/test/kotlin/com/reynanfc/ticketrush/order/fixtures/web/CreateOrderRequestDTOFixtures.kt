package com.reynanfc.ticketrush.order.fixtures.web

import com.reynanfc.ticketrush.order.adapter.`in`.web.dto.request.CreateOrderRequestDTO
import com.reynanfc.ticketrush.order.adapter.`in`.web.dto.request.OrderItemRequestDTO
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.LOT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.USER_ID
import java.util.UUID

/**
 * Request bodies for the web tests: by default the same order as `CreateOrderFixtures.aCreateOrderCommand()`,
 * so a test can expect that command.
 */
object CreateOrderRequestDTOFixtures {

    fun aCreateOrderRequest(
        userId: UUID = USER_ID,
        items: List<OrderItemRequestDTO> = listOf(anOrderItemRequest()),
    ) = CreateOrderRequestDTO(userId = userId, items = items)

    fun anOrderItemRequest(
        lotId: UUID = LOT_ID,
        quantity: Int = 2,
    ) = OrderItemRequestDTO(lotId = lotId, quantity = quantity)
}
