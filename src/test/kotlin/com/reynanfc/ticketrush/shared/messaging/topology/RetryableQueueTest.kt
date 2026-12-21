package com.reynanfc.ticketrush.shared.messaging.topology

import org.springframework.amqp.core.Binding
import org.springframework.amqp.core.DirectExchange
import org.springframework.amqp.core.Queue
import org.springframework.amqp.core.TopicExchange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Unit tests of [RetryableQueue]: the names and the arguments that make retry and DLQ work. */
class RetryableQueueTest {

    private val queue = RetryableQueue("order.saga")
    private val declarables = queue.declarables()

    private fun queueNamed(name: String) = declarables.filterIsInstance<Queue>().single { it.name == name }

    @Test
    fun `should derive every name from the base name`() {
        assertEquals("order.saga.q", queue.name)
        assertEquals("order.saga.retry.1s", queue.shortRetry)
        assertEquals("order.saga.retry.30s", queue.longRetry)
        assertEquals("order.saga.dlq", queue.deadLetter)
    }

    @Test
    fun `should declare four durable queues`() {
        val queues = declarables.filterIsInstance<Queue>()

        assertEquals(
            setOf("order.saga.q", "order.saga.retry.1s", "order.saga.retry.30s", "order.saga.dlq"),
            queues.map { it.name }.toSet(),
        )
        assertTrue(queues.all { it.isDurable && !it.isExclusive && !it.isAutoDelete })
    }

    @Test
    fun `should send dead messages of the main queue to the dlq through the dlx`() {
        val main = queueNamed("order.saga.q")

        assertEquals("dlx", main.arguments["x-dead-letter-exchange"])
        assertEquals("order.saga.dlq", main.arguments["x-dead-letter-routing-key"])
    }

    @Test
    fun `should bind the dlq to the dlx with its own name`() {
        val dlx = declarables.filterIsInstance<DirectExchange>().single()
        val binding = declarables.filterIsInstance<Binding>().single()

        assertEquals("dlx", dlx.name)
        assertTrue(dlx.isDurable)
        assertEquals("dlx", binding.exchange)
        assertEquals("order.saga.dlq", binding.destination)
        assertEquals("order.saga.dlq", binding.routingKey)
    }

    @Test
    fun `should send the waiting rooms back to the main queue after their ttl`() {
        listOf("order.saga.retry.1s" to 1_000, "order.saga.retry.30s" to 30_000).forEach { (name, ttl) ->
            val retry = queueNamed(name)

            assertEquals(ttl, retry.arguments["x-message-ttl"], name)
            assertEquals("", retry.arguments["x-dead-letter-exchange"], name)
            assertEquals("order.saga.q", retry.arguments["x-dead-letter-routing-key"], name)
        }
    }

    @Test
    fun `should leave the dlq without a ttl or a dead letter exchange`() {
        assertTrue(queueNamed("order.saga.dlq").arguments.isEmpty())
    }

    @Test
    fun `should bind the main queue to an exchange`() {
        val binding = queue.bindTo(TopicExchange("inventory.events"), "#")

        assertEquals("inventory.events", binding.exchange)
        assertEquals("order.saga.q", binding.destination)
        assertEquals(Binding.DestinationType.QUEUE, binding.destinationType)
        assertEquals("#", binding.routingKey)
    }
}
