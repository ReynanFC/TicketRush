package com.reynanfc.ticketrush.order.config

import com.reynanfc.ticketrush.inventory.api.event.InventoryEvents
import com.reynanfc.ticketrush.shared.messaging.topology.RetryableQueue
import org.springframework.amqp.core.Declarables
import org.springframework.amqp.core.TopicExchange
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * RabbitMQ topology owned by the order (#59): one saga queue for everything the order reacts to (MODELAGEM.md,
 * section 3). Bound with `#`, so it gets every inventory event and the consumer ignores the types it does not
 * handle; in step 6, `payment.events` and `ticket.events` bind to the same queue.
 */
@Configuration
class OrderMessagingConfiguration {

    @Bean
    fun orderTopology(): Declarables {
        val inventoryEvents = TopicExchange(InventoryEvents.EXCHANGE)
        return Declarables(
            listOf(inventoryEvents) + SAGA_QUEUE.declarables() + SAGA_QUEUE.bindTo(inventoryEvents, "#"),
        )
    }

    companion object {
        /** `order.saga.q`: what the order reacts to from other modules. */
        val SAGA_QUEUE = RetryableQueue("order.saga")
    }
}
