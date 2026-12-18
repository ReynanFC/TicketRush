package com.reynanfc.ticketrush.shared.messaging.adapter.out.rabbit

import com.reynanfc.ticketrush.TestcontainersConfiguration
import com.reynanfc.ticketrush.shared.messaging.relay.OutgoingMessage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.springframework.amqp.core.BindingBuilder
import org.springframework.amqp.core.Queue
import org.springframework.amqp.core.TopicExchange
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory
import org.springframework.amqp.rabbit.connection.ConnectionFactory
import org.springframework.amqp.rabbit.core.RabbitAdmin
import org.springframework.amqp.rabbit.core.RabbitTemplate
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import java.time.Duration
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * [RabbitMessagePublisher] against a real RabbitMQ (Testcontainers), with the RabbitTemplate configured by
 * application.yaml (correlated confirms, returns, mandatory). The relay and the expiration sweep are off, so only
 * this test publishes.
 */
@SpringBootTest(
    properties = [
        "ticketrush.outbox.relay.enabled=false",
        "ticketrush.inventory.expiration.enabled=false",
    ],
)
@Import(TestcontainersConfiguration::class)
class RabbitMessagePublisherTest {

    @Autowired
    private lateinit var rabbitTemplate: RabbitTemplate

    @Autowired
    private lateinit var connectionFactory: ConnectionFactory

    private lateinit var admin: RabbitAdmin
    private lateinit var publisher: RabbitMessagePublisher

    private val exchange = TopicExchange("test.events")
    private val queue = Queue("test.routed")

    @BeforeEach
    fun declareTopology() {
        admin = RabbitAdmin(connectionFactory)
        admin.declareExchange(exchange)
        admin.declareQueue(queue)
        admin.declareBinding(BindingBuilder.bind(queue).to(exchange).with("routed.#"))
        publisher = RabbitMessagePublisher(rabbitTemplate, Duration.ofSeconds(5))
    }

    @AfterEach
    fun deleteTopology() {
        admin.deleteQueue(queue.name)
        admin.deleteExchange(exchange.name)
    }

    private fun aMessage(routingKey: String = "routed.one", exchange: String = this.exchange.name): OutgoingMessage {
        val id = UUID.randomUUID()
        return OutgoingMessage(id, exchange, routingKey, """{"messageId":"$id"}""")
    }

    @Test
    fun `should confirm a message that reached a queue`() {
        val message = aMessage()

        val confirmed = publisher.publish(listOf(message))

        assertEquals(setOf(message.id), confirmed)
        val received = assertNotNull(rabbitTemplate.receive(queue.name, 2_000))
        assertEquals(message.payload, String(received.body))
        assertEquals(message.id.toString(), received.messageProperties.messageId)
        assertEquals("application/json", received.messageProperties.contentType)
    }

    @Test
    fun `should confirm every message of a batch`() {
        val messages = List(20) { aMessage() }

        val confirmed = publisher.publish(messages)

        assertEquals(messages.map { it.id }.toSet(), confirmed)
    }

    @Test
    fun `should leave out a message no queue is bound to`() {
        val routed = aMessage()
        val unroutable = aMessage(routingKey = "nobody.listens")

        val confirmed = publisher.publish(listOf(routed, unroutable))

        assertEquals(setOf(routed.id), confirmed)
    }

    @Test
    fun `should leave out a message sent to an exchange that does not exist`() {
        val confirmed = publisher.publish(listOf(aMessage(exchange = "does.not.exist")))

        assertTrue(confirmed.isEmpty())
    }

    @Test
    fun `should confirm nothing, without throwing, when the broker is down`() {
        val downFactory = CachingConnectionFactory("localhost", 1).apply {
            setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED)
            setPublisherReturns(true)
        }
        val downTemplate = RabbitTemplate(downFactory).apply { setMandatory(true) }

        try {
            val confirmed = RabbitMessagePublisher(downTemplate, Duration.ofSeconds(1)).publish(listOf(aMessage()))

            assertTrue(confirmed.isEmpty())
        } finally {
            downFactory.destroy()
        }
    }
}
