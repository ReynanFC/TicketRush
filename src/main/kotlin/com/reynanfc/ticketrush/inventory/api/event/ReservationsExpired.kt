package com.reynanfc.ticketrush.inventory.api.event

import java.util.UUID

/**
 * Integration event: the inventory's clock expired the reservations of [orderId] and their tickets are already back
 * in the stock (ADR 0006, section 3). Only plain data, like `CatalogEventPublished`.
 *
 * Published inside the sweep's transaction; listeners that must only see committed data use
 * `@TransactionalEventListener(AFTER_COMMIT)`. In step 6 it becomes the body of a RabbitMQ message.
 */
data class ReservationsExpired(
    val orderId: UUID,
)
