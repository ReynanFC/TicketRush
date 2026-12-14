package com.reynanfc.ticketrush.order.domain.exception

import java.util.UUID

/**
 * The buyer already has an order with this Idempotency-Key (#39): a twin request (double click, network retry)
 * saved it first. This one lost the race on the unique constraint, and its transaction rolled back together with
 * its reservation, so no ticket was held twice.
 *
 * Internal: [com.reynanfc.ticketrush.order.application.service.CreateOrderService] catches it and answers with the
 * twin's order. It should never reach the web layer.
 *
 * Thrown by the repository adapter, which translates Spring's `DataIntegrityViolationException` for the constraint
 * `orders_user_idempotency_key_unique`, so the core never sees a Spring exception.
 */
class DuplicateIdempotencyKeyException(
    val userId: UUID,
    val idempotencyKey: UUID,
    cause: Throwable? = null,
) : OrderException("User $userId already has an order with Idempotency-Key $idempotencyKey", cause)
