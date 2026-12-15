package com.reynanfc.ticketrush.order.domain.exception

import java.util.UUID

/**
 * Another request changed the order between this one's read and its save (optimistic lock, #31), such as paying and
 * cancelling at the same time. The loser changed nothing; trying again reads the new state and gets the right answer
 * from the state machine ("a Paid order does not accept a cancellation").
 *
 * Thrown by the repository adapter, which translates Spring's `OptimisticLockingFailureException`, so the core never
 * sees a Spring exception.
 */
class ConcurrentOrderUpdateException(
    val orderId: UUID,
    cause: Throwable? = null,
) : OrderException("Order $orderId was changed by another request; read it again and retry", cause)
