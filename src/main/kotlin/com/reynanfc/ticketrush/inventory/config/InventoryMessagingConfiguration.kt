package com.reynanfc.ticketrush.inventory.config

import com.reynanfc.ticketrush.catalog.api.event.CatalogEvents
import com.reynanfc.ticketrush.inventory.api.event.InventoryEvents
import com.reynanfc.ticketrush.shared.messaging.topology.RetryableQueue
import org.springframework.amqp.core.Declarables
import org.springframework.amqp.core.TopicExchange
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * RabbitMQ topology owned by the inventory (#59): the exchange it publishes to, and its queue for the catalog's
 * events (the consumer comes with #62).
 */
@Configuration
class InventoryMessagingConfiguration {

    @Bean
    fun inventoryTopology(): Declarables {
        val catalogEvents = TopicExchange(CatalogEvents.EXCHANGE)
        return Declarables(
            listOf(TopicExchange(InventoryEvents.EXCHANGE), catalogEvents) +
                CATALOG_QUEUE.declarables() +
                CATALOG_QUEUE.bindTo(catalogEvents, CatalogEvents.EVENT_PUBLISHED),
        )
    }

    companion object {
        /** `inventory.catalog.q`: the catalog's events the inventory reacts to (stock created on publish). */
        val CATALOG_QUEUE = RetryableQueue("inventory.catalog")
    }
}
