package com.reynanfc.ticketrush.order.domain.model

import com.reynanfc.ticketrush.order.domain.exception.DuplicateSectorException
import com.reynanfc.ticketrush.order.domain.exception.ItemsFromDifferentEventsException
import com.reynanfc.ticketrush.order.domain.exception.TooManyTicketsException
import com.reynanfc.ticketrush.order.domain.state.Created
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import com.reynanfc.ticketrush.order.domain.state.OrderState
import com.reynanfc.ticketrush.order.domain.state.Transition
import java.util.UUID

/**
 * Aggregate root of the order.
 *
 * Enforces creation invariants (ADR 0005) and delegates lifecycle transitions
 * to the [OrderState] machine (ADR 0006).
 */
class Order private constructor(
    val id: UUID,
    val userId: UUID,
    val eventId: UUID,
    val items: List<OrderItem>,
) {
    var state: OrderState = Created
        private set

    val totalCents: Long
        get() = items.sumOf { it.totalCents }

    companion object {
        const val MAX_TICKETS = 4

        /**
         * Creates a new order in [Created], checking the rules of ADR 0005.
         *
         * @throws IllegalArgumentException if [items] is empty
         * @throws ItemsFromDifferentEventsException if the items are from more than one event
         * @throws DuplicateSectorException if a sector appears twice
         * @throws TooManyTicketsException if the quantities add up to more than [MAX_TICKETS]
         */
        fun place(userId: UUID, items: List<PlacedItem>): Order {
            require(items.isNotEmpty()) { "Items must not be empty" }

            val eventIds = items.map { it.eventId }.toSet()
            if (eventIds.size != 1) throw ItemsFromDifferentEventsException(eventIds)

            items.groupingBy { it.sectorId }
                .eachCount()
                .firstNotNullOfOrNull { (sectorId, count) -> sectorId.takeIf { count > 1 } }
                ?.let { throw DuplicateSectorException(it) }

            val totalTickets = items.sumOf { it.quantity }
            if (totalTickets > MAX_TICKETS) {
                throw TooManyTicketsException(totalTickets, MAX_TICKETS)
            }

            return Order(
                id = UUID.randomUUID(),
                userId = userId,
                eventId = eventIds.first(),
                items = items.map { it.toOrderItem() },
            )
        }
    }

    /**
     * Hands [event] to the current state and moves to the state it returns.
     * The returned [Transition] carries the actions the use case must run (confirm, release...).
     * An event the current state does not expect is ignored: the state stays the same and there are no actions.
     */
    fun apply(event: OrderEvent): Transition {
        val transition = state.on(event)

        state = transition.next

        return transition
    }
}