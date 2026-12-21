package com.reynanfc.ticketrush.shared.messaging.topology

import com.reynanfc.ticketrush.TestcontainersConfiguration
import com.reynanfc.ticketrush.catalog.api.event.CatalogEvents
import com.reynanfc.ticketrush.inventory.api.event.InventoryEvents
import com.reynanfc.ticketrush.inventory.config.InventoryMessagingConfiguration.Companion.CATALOG_QUEUE
import com.reynanfc.ticketrush.order.config.OrderMessagingConfiguration.Companion.SAGA_QUEUE
import org.junit.jupiter.api.BeforeEach
import org.springframework.amqp.core.AmqpAdmin
import org.springframework.amqp.rabbit.core.RabbitTemplate
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The topology of #59 against a real RabbitMQ: the app starts, declares everything, and the routes work.
 * No consumers exist yet, so messages stay in the queues until the test reads them. The relay and the sweep are
 * off, so only this test publishes.
 */
@SpringBootTest(
    properties = [
        "ticketrush.outbox.relay.enabled=false",
        "ticketrush.inventory.expiration.enabled=false",
    ],
)
@Import(TestcontainersConfiguration::class)
class RabbitTopologyTest {

    @Autowired
    private lateinit var rabbitTemplate: RabbitTemplate

    @Autowired
    private lateinit var amqpAdmin: AmqpAdmin

    private val allQueues = listOf(SAGA_QUEUE, CATALOG_QUEUE)
        .flatMap { listOf(it.name, it.shortRetry, it.longRetry, it.deadLetter) }

    @BeforeEach
    fun emptyQueues() {
        allQueues.forEach { amqpAdmin.purgeQueue(it, false) }
    }

    private fun exchangeExists(name: String): Boolean = rabbitTemplate.execute { channel ->
        channel.exchangeDeclarePassive(name)
        true
    } ?: false

    private fun receive(queue: String, timeoutMillis: Long = 2_000) = rabbitTemplate.receive(queue, timeoutMillis)

    @Test
    fun `should declare every queue on startup`() {
        allQueues.forEach { assertNotNull(amqpAdmin.getQueueInfo(it), "queue $it is missing") }
    }

    @Test
    fun `should declare the exchanges on startup`() {
        listOf(CatalogEvents.EXCHANGE, InventoryEvents.EXCHANGE, RetryableQueue.DLX).forEach {
            assertEquals(true, exchangeExists(it), "exchange $it is missing")
        }
    }

    @Test
    fun `should route every inventory event to the order saga queue`() {
        rabbitTemplate.convertAndSend(InventoryEvents.EXCHANGE, "inventory.anything-at-all", "hello")

        assertEquals("hello", receive(SAGA_QUEUE.name)?.let { String(it.body) })
    }

    @Test
    fun `should route only event-published from the catalog to the inventory`() {
        rabbitTemplate.convertAndSend(CatalogEvents.EXCHANGE, "catalog.something-else", "ignored")
        rabbitTemplate.convertAndSend(CatalogEvents.EXCHANGE, CatalogEvents.EVENT_PUBLISHED, "published")

        assertEquals("published", receive(CATALOG_QUEUE.name)?.let { String(it.body) })
        assertNull(receive(CATALOG_QUEUE.name, 200))
    }

    @Test
    fun `should bring a message back from the short retry queue after its ttl`() {
        rabbitTemplate.convertAndSend(RetryableQueue.DEFAULT_EXCHANGE, SAGA_QUEUE.shortRetry, "try again")

        assertNull(receive(SAGA_QUEUE.name, 200), "came back before the TTL")
        assertEquals("try again", receive(SAGA_QUEUE.name, 5_000)?.let { String(it.body) })
    }

    @Test
    fun `should move a rejected message to the dlq`() {
        rabbitTemplate.convertAndSend(RetryableQueue.DEFAULT_EXCHANGE, SAGA_QUEUE.name, "poison")

        rabbitTemplate.execute { channel ->
            val delivery = assertNotNull(channel.basicGet(SAGA_QUEUE.name, false))
            channel.basicReject(delivery.envelope.deliveryTag, false)
        }

        assertEquals("poison", receive(SAGA_QUEUE.deadLetter)?.let { String(it.body) })
    }
}
