package com.reynanfc.ticketrush.inventory.api.event

/**
 * Where the inventory publishes its events (MODELAGEM.md, section 3). A topic exchange: each consumer binds
 * the routing keys it cares about, such as `#` for the order's saga queue or `inventory.*` for the catalog.
 */
object InventoryEvents {
    const val EXCHANGE = "inventory.events"
    const val PRODUCER = "inventory"
}
