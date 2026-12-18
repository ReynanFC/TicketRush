package com.reynanfc.ticketrush.shared.messaging.adapter.out.rabbit

import com.reynanfc.ticketrush.shared.messaging.relay.MessagePublisher
import com.reynanfc.ticketrush.shared.messaging.relay.OutgoingMessage
import org.slf4j.LoggerFactory
import org.springframework.amqp.core.MessageBuilder
import org.springframework.amqp.core.MessageProperties
import org.springframework.amqp.rabbit.connection.CorrelationData
import org.springframework.amqp.rabbit.core.RabbitTemplate
import java.time.Duration
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Output adapter: implements [MessagePublisher] with Spring AMQP, publisher confirms and returns.
 *
 * The whole batch is sent first, each message with its own [CorrelationData], and only then are the confirms
 * awaited: they arrive in parallel, so a batch costs about one round trip to the broker instead of one per message.
 *
 * A confirm with `ack = true` means "the broker took it", not "a queue got it": an unroutable message is acked too.
 * With `mandatory`, such a message also comes back as a return, set on its CorrelationData before the confirm
 * completes, so both are checked.
 */
class RabbitMessagePublisher(
    private val rabbitTemplate: RabbitTemplate,
    private val confirmTimeout: Duration,
) : MessagePublisher {

    override fun publish(messages: List<OutgoingMessage>): Set<UUID> {
        val sent = messages.mapNotNull { message ->
            val correlation = CorrelationData(message.id.toString())

            try {
                rabbitTemplate.send(message.exchange, message.routingKey, toAmqp(message), correlation)
                message.id to correlation
            } catch (e: Exception) {
                log.warn("Could not publish id={} reason={}", message.id, e.message)
                null
            }
        }
        return sent.filter { (id, correlation) -> isConfirmed(id, correlation) }
            .map { (id, _) -> id }
            .toSet()
    }


    /**
     * True only if the broker acked the message within [confirmTimeout] and did not return it.
     *
     * Docs: https://docs.spring.io/spring-amqp/reference/amqp/template.html#template-confirms
     */
    private fun isConfirmed(id: UUID, correlation: CorrelationData): Boolean {
        val confirm = try {
            correlation.future.get(confirmTimeout.toMillis(), TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            log.warn("No confirm id={} reason={}", id, e.message)
            return false
        }
        if (!confirm.ack) {
            log.warn("Broker refused id={} reason={}", id, confirm.reason())
            return false
        }
        if (correlation.returned != null) {
            log.warn("Unroutable id={} replyText={}", id, correlation.returned?.replyText)
            return false
        }
        return true
    }

    private fun toAmqp(message: OutgoingMessage) = MessageBuilder.withBody(message.payload.toByteArray())
        .setContentType(MessageProperties.CONTENT_TYPE_JSON)
        .setContentEncoding(Charsets.UTF_8.name())
        .setMessageId(message.id.toString())
        .build()

    companion object {
        private val log = LoggerFactory.getLogger(RabbitMessagePublisher::class.java)
    }
}
