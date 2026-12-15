package com.reynanfc.ticketrush.order.domain.exception

import java.util.UUID

/**
 * The Idempotency-Key was already used by this buyer for an order with other items (#39).
 *
 * A retry sends the same body, so a different body with the same key is a client bug (it reused a key that belongs
 * to another purchase). Returning the old order would hide the bug, and creating a new one would break the promise
 * "one key, one order", so the request is refused (422).
 */
class IdempotencyKeyReusedException(
    val idempotencyKey: UUID,
    val orderId: UUID,
) : OrderException("Idempotency-Key $idempotencyKey was already used by order $orderId with different items")
