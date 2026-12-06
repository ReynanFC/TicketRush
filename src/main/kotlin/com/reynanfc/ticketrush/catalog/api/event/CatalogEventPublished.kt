package com.reynanfc.ticketrush.catalog.api.event

import java.util.UUID

// Integration event: the public contract the catalog sends when an event goes on sale (ADR 0003).
// Only plain data, never domain classes. This is the only catalog class other modules may import.
// In step 6 it becomes the body of the RabbitMQ message.
data class CatalogEventPublished(
    val eventId: UUID,
    val lots: List<PublishedLot>,
) {
    data class PublishedLot(
        val lotId: UUID,
        val sectorId: UUID,
        val quantity: Int,
    )
}
