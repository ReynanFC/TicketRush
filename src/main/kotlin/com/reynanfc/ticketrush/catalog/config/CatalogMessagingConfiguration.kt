package com.reynanfc.ticketrush.catalog.config

import com.reynanfc.ticketrush.catalog.api.event.CatalogEvents
import org.springframework.amqp.core.Declarables
import org.springframework.amqp.core.TopicExchange
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * RabbitMQ topology owned by the catalog (#59): the exchange it publishes to. The queues that read it belong to
 * their consumers. In step 6 this moves to the catalog service as is.
 */
@Configuration
class CatalogMessagingConfiguration {

    @Bean
    fun catalogTopology() = Declarables(TopicExchange(CatalogEvents.EXCHANGE))
}
