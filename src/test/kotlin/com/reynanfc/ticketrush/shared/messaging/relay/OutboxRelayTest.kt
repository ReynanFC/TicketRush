package com.reynanfc.ticketrush.shared.messaging.relay

import com.reynanfc.ticketrush.TestcontainersConfiguration
import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.entity.OutboxStatus
import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.repository.SpringDataOutboxRepository
import com.reynanfc.ticketrush.shared.messaging.fixtures.OutboxFixtures.NOW
import com.reynanfc.ticketrush.shared.messaging.fixtures.OutboxFixtures.anOutboxRow
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Nested
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.context.annotation.Import
import org.springframework.data.repository.findByIdOrNull
import org.springframework.transaction.IllegalTransactionStateException
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Integration test of [OutboxRelay] against a real Postgres, with a fake [MessagePublisher] in place of RabbitMQ:
 * what is tested here is the bookkeeping (SENT, attempts, FAILED) and the SKIP LOCKED batch, not the broker.
 * The broker side is in RabbitMessagePublisherTest.
 *
 * No test transaction: the relay opens its own, like in production.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration::class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OutboxRelayTest {

    @Autowired
    private lateinit var outboxRepository: SpringDataOutboxRepository

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    private val clock = Clock.fixed(NOW, ZoneOffset.UTC)

    /** Records every message it gets. Confirms all of them unless told otherwise. */
    private class FakePublisher(
        private val delayMillis: Long = 0,
        var brokerUp: Boolean = true,
    ) : MessagePublisher {
        val published = ConcurrentLinkedQueue<UUID>()

        override fun publish(messages: List<OutgoingMessage>): Set<UUID> {
            published += messages.map { it.id }
            Thread.sleep(delayMillis)
            return if (brokerUp) messages.map { it.id }.toSet() else emptySet()
        }
    }

    private fun relay(publisher: MessagePublisher, batchSize: Int = 100, maxAttempts: Int = 3) =
        OutboxRelay(outboxRepository, publisher, TransactionTemplate(transactionManager), clock, batchSize, maxAttempts)

    @AfterEach
    fun cleanUp() {
        outboxRepository.deleteAll()
    }

    @Nested
    inner class Confirmed {

        @Test
        fun `should mark a confirmed message as sent`() {
            val row = outboxRepository.save(anOutboxRow())

            val sent = relay(FakePublisher()).publishPending()

            assertEquals(1, sent)
            val found = assertNotNull(outboxRepository.findByIdOrNull(row.id))
            assertEquals(OutboxStatus.SENT, found.status)
            assertEquals(NOW, found.sentAt)
            assertEquals(1, found.attempts)
        }

        @Test
        fun `should hand the row's exchange, routing key and payload to the publisher`() {
            val row = outboxRepository.save(anOutboxRow(exchange = "order.events", routingKey = "order.paid"))
            val received = mutableListOf<OutgoingMessage>()

            relay(MessagePublisher { messages -> received += messages; messages.map { it.id }.toSet() }).publishPending()

            // The payload as Postgres returns it: jsonb normalizes the text (spaces, key order), so it is read back.
            val storedPayload = assertNotNull(outboxRepository.findByIdOrNull(row.id)).payload
            assertEquals(listOf(OutgoingMessage(row.id, "order.events", "order.paid", storedPayload)), received)
        }

        @Test
        fun `should do nothing when there is nothing pending`() {
            val publisher = FakePublisher()

            assertEquals(0, relay(publisher).publishPending())

            assertTrue(publisher.published.isEmpty())
        }
    }

    @Nested
    inner class NotConfirmed {

        @Test
        fun `should keep an unconfirmed message pending and count the attempt`() {
            val row = outboxRepository.save(anOutboxRow())

            val sent = relay(FakePublisher(brokerUp = false)).publishPending()

            assertEquals(0, sent)
            val found = assertNotNull(outboxRepository.findByIdOrNull(row.id))
            assertEquals(OutboxStatus.PENDING, found.status)
            assertEquals(1, found.attempts)
            assertNull(found.sentAt)
        }

        @Test
        fun `should send the message once the broker is back`() {
            val row = outboxRepository.save(anOutboxRow())
            val publisher = FakePublisher(brokerUp = false)
            val relay = relay(publisher)

            relay.publishPending()
            publisher.brokerUp = true
            relay.publishPending()

            val found = assertNotNull(outboxRepository.findByIdOrNull(row.id))
            assertEquals(OutboxStatus.SENT, found.status)
            assertEquals(2, found.attempts)
        }

        @Test
        fun `should give up after the last attempt`() {
            val row = outboxRepository.save(anOutboxRow(attempts = 2))

            relay(FakePublisher(brokerUp = false), maxAttempts = 3).publishPending()

            val found = assertNotNull(outboxRepository.findByIdOrNull(row.id))
            assertEquals(OutboxStatus.FAILED, found.status)
            assertEquals(3, found.attempts)
        }

        @Test
        fun `should mark only the confirmed messages of a batch`() {
            val confirmedRow = outboxRepository.save(anOutboxRow())
            val unconfirmedRow = outboxRepository.save(anOutboxRow())

            relay(MessagePublisher { setOf(confirmedRow.id) }).publishPending()

            assertEquals(OutboxStatus.SENT, outboxRepository.findByIdOrNull(confirmedRow.id)?.status)
            assertEquals(OutboxStatus.PENDING, outboxRepository.findByIdOrNull(unconfirmedRow.id)?.status)
        }
    }

    @Nested
    inner class Batch {

        @Test
        fun `should skip messages that are already sent or failed`() {
            outboxRepository.save(anOutboxRow(status = OutboxStatus.SENT, sentAt = NOW))
            outboxRepository.save(anOutboxRow(status = OutboxStatus.FAILED, attempts = 3))
            val pending = outboxRepository.save(anOutboxRow())
            val publisher = FakePublisher()

            relay(publisher).publishPending()

            assertEquals(listOf(pending.id), publisher.published.toList())
        }

        @Test
        fun `should take the oldest messages first, up to the batch size`() {
            val oldest = outboxRepository.save(anOutboxRow(createdAt = NOW.minusSeconds(30)))
            val middle = outboxRepository.save(anOutboxRow(createdAt = NOW.minusSeconds(20)))
            outboxRepository.save(anOutboxRow(createdAt = NOW.minusSeconds(10)))
            val publisher = FakePublisher()

            relay(publisher, batchSize = 2).publishPending()

            assertEquals(listOf(oldest.id, middle.id), publisher.published.toList())
        }

        @Test
        fun `should refuse to lock the batch without a transaction`() {
            assertFailsWith<IllegalTransactionStateException> { outboxRepository.findPendingWithSkipLocked(10) }
        }
    }

    @Nested
    inner class Concurrency {

        /**
         * Two instances of the app run the relay at the same moment. The publisher is slow, so the first
         * relay still holds its rows when the second one looks: SKIP LOCKED must hand it the other rows, or none.
         */
        @Test
        fun `should publish each message once when two relays run at the same time`() {
            val rows = (1..20).map { outboxRepository.save(anOutboxRow(createdAt = NOW.minusSeconds(it.toLong()))) }
            val publisher = FakePublisher(delayMillis = 300)
            val start = CountDownLatch(1)
            val executor = Executors.newFixedThreadPool(2)

            repeat(2) {
                executor.submit {
                    start.await()
                    relay(publisher, batchSize = 10).publishPending()
                }
            }
            start.countDown()
            executor.shutdown()
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS))

            val published = publisher.published.toList()
            assertEquals(published.size, published.toSet().size, "a message was published twice")
            assertEquals(rows.map { it.id }.toSet(), published.toSet())
            assertTrue(outboxRepository.findAll().all { it.status == OutboxStatus.SENT })
        }
    }
}
