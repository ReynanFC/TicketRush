package com.reynanfc.ticketrush.catalog.api.event

/** Where the catalog publishes its events (MODELAGEM.md, section 3). A topic exchange, like `InventoryEvents`. */
object CatalogEvents {
    const val EXCHANGE = "catalog.events"
    const val PRODUCER = "catalog"

    /** Routing key of [CatalogEventPublished]. Its message type and version come with #62. */
    const val EVENT_PUBLISHED = "catalog.event-published"
}
