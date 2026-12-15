package com.reynanfc.ticketrush.order.adapter.out.persistence.mapper

import com.reynanfc.ticketrush.order.adapter.out.persistence.entity.OrderEntity
import com.reynanfc.ticketrush.order.adapter.out.persistence.entity.OrderItemEmbeddable
import com.reynanfc.ticketrush.order.domain.model.Order
import com.reynanfc.ticketrush.order.domain.model.OrderItem
import com.reynanfc.ticketrush.order.domain.state.AwaitingPayment
import com.reynanfc.ticketrush.order.domain.state.Cancelled
import com.reynanfc.ticketrush.order.domain.state.Created
import com.reynanfc.ticketrush.order.domain.state.Expired
import com.reynanfc.ticketrush.order.domain.state.OrderState
import com.reynanfc.ticketrush.order.domain.state.Paid
import com.reynanfc.ticketrush.order.domain.state.Rejected

/**
 * Translates the [Order] aggregate to its database shape and back.
 *
 * Going back uses [Order.restore], so a PAID order is rebuilt as PAID, without replaying the events.
 */
object OrderPersistenceMapper {

    fun toEntity(order: Order) = OrderEntity(
        id = order.id,
        idempotencyKey = order.idempotencyKey,
        userId = order.userId,
        eventId = order.eventId,
        status = toColumn(order.state),
        items = order.items.map(::toEmbeddable).toMutableList(),
        version = order.version,
    )

    fun toDomain(entity: OrderEntity) = Order.restore(
        id = entity.id,
        idempotencyKey = entity.idempotencyKey,
        userId = entity.userId,
        eventId = entity.eventId,
        items = entity.items.map(::toDomain),
        state = toState(entity.status),
        version = checkNotNull(entity.version) { "Order ${entity.id} was loaded without a version" },
    )

    /**
     * The text saved in `orders.status`. Must match the CHECK constraint of V4.
     *
     * No `else`: a new state does not compile until it gets a column value (and a migration for the CHECK).
     */
    fun toColumn(state: OrderState): String = when (state) {
        Created -> "CREATED"
        AwaitingPayment -> "AWAITING_PAYMENT"
        Paid -> "PAID"
        Expired -> "EXPIRED"
        Cancelled -> "CANCELLED"
        Rejected -> "REJECTED"
    }

    /**
     * The opposite of [toColumn].
     *
     * A `when` over a String always needs an `else`. Here it is an error, not an ignore: an unknown status means
     * the database and the code disagree, and guessing a state would corrupt the order.
     *
     * @throws IllegalStateException if [column] is not a known status
     */
    fun toState(column: String): OrderState = when (column) {
        "CREATED" -> Created
        "AWAITING_PAYMENT" -> AwaitingPayment
        "PAID" -> Paid
        "EXPIRED" -> Expired
        "CANCELLED" -> Cancelled
        "REJECTED" -> Rejected
        else -> error("Unknown order status in the database: $column")
    }

    private fun toEmbeddable(item: OrderItem) = OrderItemEmbeddable(
        sectorId = item.sectorId,
        lotId = item.lotId,
        quantity = item.quantity,
        unitPriceCents = item.unitPriceCents,
    )

    private fun toDomain(embeddable: OrderItemEmbeddable) = OrderItem(
        sectorId = embeddable.sectorId,
        lotId = embeddable.lotId,
        quantity = embeddable.quantity,
        unitPriceCents = embeddable.unitPriceCents,
    )
}
