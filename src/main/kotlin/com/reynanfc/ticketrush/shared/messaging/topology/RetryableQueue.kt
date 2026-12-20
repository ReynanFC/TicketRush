package com.reynanfc.ticketrush.shared.messaging.topology

import org.springframework.amqp.core.Binding
import org.springframework.amqp.core.BindingBuilder
import org.springframework.amqp.core.Declarable
import org.springframework.amqp.core.DirectExchange
import org.springframework.amqp.core.Exchange
import org.springframework.amqp.core.Queue
import org.springframework.amqp.core.QueueBuilder
import java.time.Duration

/**
 * The queue pattern every consumer uses (MODELAGEM.md, section 3, "Retry e DLQ de cada fila"), built from one
 * base name. For `order.saga`:
 *
 * ```
 * order.saga.q          main queue, the consumer reads it          dead letters → dlx → order.saga.dlq
 * order.saga.retry.1s   waiting room, no consumer, TTL 1 s         dead letters → "" → order.saga.q
 * order.saga.retry.30s  waiting room, no consumer, TTL 30 s        dead letters → "" → order.saga.q
 * order.saga.dlq        dead messages wait here for someone to look
 * ```
 *
 * A message dies when the consumer rejects it without requeue, or when its TTL runs out. A dead message is
 * republished to the queue's dead letter exchange (DLX), with the dead letter routing key if one is set.
 * The consumer decides between retry and DLQ (#60); this class only declares the queues.
 *
 * All queues are classic and durable: they survive a broker restart, and RabbitMQ 4 refuses transient
 * non-exclusive queues.
 *
 * @property baseName the name without suffix, such as `order.saga`.
 */
data class RetryableQueue(val baseName: String) {

    val name = "$baseName.q"
    val shortRetry = "$baseName.retry.1s"
    val longRetry = "$baseName.retry.30s"
    val deadLetter = "$baseName.dlq"

    /** Everything to declare for this queue, the shared [DLX] included (declaring it twice is harmless). */
    fun declarables(): List<Declarable> {
        val dlx = DirectExchange(DLX, true, false)

        val mainQueue = QueueBuilder.durable(name)
            .deadLetterExchange(DLX)
            .deadLetterRoutingKey(deadLetter)
            .build()

        val shortQueue = waitingRoom(shortRetry, SHORT_DELAY)
        val longQueue = waitingRoom(longRetry, LONG_DELAY)

        val dlq = QueueBuilder.durable(deadLetter).build()
        val dlqBinding = BindingBuilder.bind(dlq).to(dlx).with(deadLetter)

        return listOf(dlx, mainQueue, shortQueue, longQueue, dlq, dlqBinding)
    }

    /** The binding of the main queue to an exchange; part of the consumer's topology, not of the pattern. */
    fun bindTo(exchange: Exchange, routingKey: String): Binding =
        Binding(name, Binding.DestinationType.QUEUE, exchange.name, routingKey, null)

    /** TTL, then back to the main queue through the default exchange "", which routes by queue name. */
    private fun waitingRoom(queueName: String, delay: Duration): Queue =
        QueueBuilder.durable(queueName)
            .ttl(delay.toMillis().toInt())
            .deadLetterExchange(DEFAULT_EXCHANGE)
            .deadLetterRoutingKey(name)
            .build()


    companion object {
        /** One dead letter exchange for every queue. Direct: each DLQ is bound with its own name. */
        const val DLX = "dlx"

        /** RabbitMQ's default exchange: routes a message straight to the queue named by its routing key. */
        const val DEFAULT_EXCHANGE = ""

        val SHORT_DELAY: Duration = Duration.ofSeconds(1)
        val LONG_DELAY: Duration = Duration.ofSeconds(30)
    }
}
