package com.reynanfc.ticketrush.order.adapter.`in`.web.mapper

import com.reynanfc.ticketrush.order.adapter.`in`.web.dto.request.CreateOrderRequestDTO
import com.reynanfc.ticketrush.order.adapter.`in`.web.dto.response.OrderItemResponseDTO
import com.reynanfc.ticketrush.order.adapter.`in`.web.dto.response.OrderResponseDTO
import com.reynanfc.ticketrush.order.application.port.`in`.command.CreateOrderCommand
import com.reynanfc.ticketrush.order.domain.model.Order
import com.reynanfc.ticketrush.order.domain.model.OrderItem
import com.reynanfc.ticketrush.order.domain.state.AwaitingPayment
import com.reynanfc.ticketrush.order.domain.state.Cancelled
import com.reynanfc.ticketrush.order.domain.state.Created
import com.reynanfc.ticketrush.order.domain.state.Expired
import com.reynanfc.ticketrush.order.domain.state.OrderState
import com.reynanfc.ticketrush.order.domain.state.Paid
import com.reynanfc.ticketrush.order.domain.state.Rejected
import java.util.UUID

/**
 * Translates between the API's shape and the core: request DTO → command on the way in, domain → response DTO on the
 * way out.
 */
object OrderWebMapper {

    /** The key comes from the Idempotency-Key header, not from the body: it is about the delivery, not the purchase. */
    fun toCommand(request: CreateOrderRequestDTO, idempotencyKey: UUID) = CreateOrderCommand(
        userId = request.userId,
        idempotencyKey = idempotencyKey,
        items = request.items.map { CreateOrderCommand.Item(lotId = it.lotId, quantity = it.quantity) },
    )

    fun toResponse(order: Order) = OrderResponseDTO(
        id = order.id,
        userId = order.userId,
        eventId = order.eventId,
        status = toStatus(order.state),
        totalCents = order.totalCents,
        items = order.items.map(::toResponse),
    )

    /**
     * The API's name for each state, the same text as the database column today. Its own `when` and not
     * `OrderPersistenceMapper.toColumn`: the API is a public contract and the column is an internal detail,
     * so each one may change without dragging the other along.
     */
    fun toStatus(state: OrderState): String = when (state) {
        Created -> "CREATED"
        AwaitingPayment -> "AWAITING_PAYMENT"
        Paid -> "PAID"
        Cancelled -> "CANCELLED"
        Expired -> "EXPIRED"
        Rejected -> "REJECTED"
    }

    private fun toResponse(item: OrderItem) = OrderItemResponseDTO(
        sectorId = item.sectorId,
        lotId = item.lotId,
        quantity = item.quantity,
        unitPriceCents = item.unitPriceCents,
        totalCents = item.totalCents,
    )
}
