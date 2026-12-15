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
    val idempotencyKey: UUID,
    val userId: UUID,
    val eventId: UUID,
    val items: List<OrderItem>,
) {
    var state: OrderState = Created
        private set

    /**
     * Optimistic lock (#31): the version this copy was read with. Null until the order is first saved.
     *
     * The domain never uses it in a rule; it only carries it so the adapter can detect a stale save.
     */
    var version: Long? = null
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
        fun place(userId: UUID, items: List<PlacedItem>, idempotencyKey: UUID): Order {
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
                idempotencyKey = idempotencyKey,
            )
        }

        /**
         * Rebuilds an order read from the database, in the [state] and [version] it was saved with.
         *
         * Does not check the rules of ADR 0005 again: they were checked by [place] when the order was born,
         * and the items never change after that.
         */
        fun restore(
            id: UUID,
            idempotencyKey: UUID,
            userId: UUID,
            eventId: UUID,
            items: List<OrderItem>,
            state: OrderState,
            version: Long,
        ): Order {
            return Order(
                id = id,
                userId = userId,
                eventId = eventId,
                items = items,
                idempotencyKey = idempotencyKey,
            ).apply {
                this.state = state
                this.version = version
            }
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

    /**
     * Whether [requested] asks for the same lots in the same quantities as this order, in any order (#39).
     *
     * Takes plain `lotId to quantity` pairs, not the use case's command: the domain does not know the application
     * layer. The size check catches a request with fewer or more items; the sets ignore the order of the items.
     */
    fun hasSameItemsAs(requested: List<Pair<UUID, Int>>): Boolean {
        if (items.size != requested.size) return false

        val existingPairs = items.map { it.lotId to it.quantity }.toSet()

        return existingPairs == requested.toSet()
    }
}