package com.reynanfc.ticketrush.shared.messaging.config

import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.repository.SpringDataOutboxRepository
import com.reynanfc.ticketrush.shared.messaging.adapter.out.rabbit.RabbitMessagePublisher
import com.reynanfc.ticketrush.shared.messaging.relay.MessagePublisher
import com.reynanfc.ticketrush.shared.messaging.relay.OutboxCleanup
import com.reynanfc.ticketrush.shared.messaging.relay.OutboxRelay
import org.springframework.amqp.rabbit.core.RabbitTemplate
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Duration

/** Wires the outbox relay (#58, ADR 0007). The settings live under `ticketrush.outbox` in application.yaml. */
@Configuration
class MessagingConfiguration {

    @Bean
    fun messagePublisher(
        rabbitTemplate: RabbitTemplate,
        @Value("\${ticketrush.outbox.relay.confirm-timeout:PT5S}") confirmTimeout: Duration,
    ): MessagePublisher = RabbitMessagePublisher(rabbitTemplate, confirmTimeout)

    /**
     * Not wrapped here: [OutboxRelay] opens its own transaction with the TransactionTemplate, because the whole
     * run (lock, publish, mark) must happen inside one transaction (ADR 0007, option A of #58).
     */
    @Bean
    fun outboxRelay(
        outboxRepository: SpringDataOutboxRepository,
        messagePublisher: MessagePublisher,
        transactionTemplate: TransactionTemplate,
        clock: Clock,
        @Value("\${ticketrush.outbox.relay.batch-size:100}") batchSize: Int,
        @Value("\${ticketrush.outbox.relay.max-attempts:10}") maxAttempts: Int,
    ) = OutboxRelay(outboxRepository, messagePublisher, transactionTemplate, clock, batchSize, maxAttempts)

    @Bean
    fun outboxCleanup(
        outboxRepository: SpringDataOutboxRepository,
        clock: Clock,
        @Value("\${ticketrush.outbox.retention:P7D}") retention: Duration,
    ) = OutboxCleanup(outboxRepository, clock, retention)
}
