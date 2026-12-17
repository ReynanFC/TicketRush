package com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence

import com.reynanfc.ticketrush.TestcontainersConfiguration
import com.reynanfc.ticketrush.shared.messaging.MessageEnvelope
import com.reynanfc.ticketrush.shared.messaging.SamplePayload
import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.entity.OutboxStatus
import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.repository.SpringDataOutboxRepository
import org.junit.jupiter.api.AfterEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.json.AutoConfigureJson
import org.springframework.context.annotation.Import
import org.springframework.data.repository.findByIdOrNull
import org.springframework.transaction.IllegalTransactionStateException
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import tools.jackson.databind.json.JsonMapper
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Integration test of [JpaOutboxWriter] against a real Postgres with V7 applied (the three tests of #57).
 *
 * No test transaction, like JpaInventoryRepositoryTest: each test opens (or does not open) its own, because
 * the transaction is exactly what is being tested. `@AutoConfigureJson` brings the JsonMapper the adapter needs,
 * which `@DataJpaTest` leaves out.
 */
@DataJpaTest
@AutoConfigureJson
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration::class, JpaOutboxWriter::class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class JpaOutboxWriterTest {

    @Autowired
    private lateinit var outboxWriter: JpaOutboxWriter

    @Autowired
    private lateinit var springDataRepository: SpringDataOutboxRepository

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    private val orderId = UUID.fromString("00000000-0000-0000-0000-000000000001")

    private val envelope = MessageEnvelope.create(
        type = "inventory.reservations-expired.v1",
        version = 1,
        producer = "inventory",
        payload = SamplePayload(orderId = orderId),
        occurredAt = Instant.parse("2026-12-16T12:00:00Z"),
    )

    @AfterEach
    fun cleanUp() {
        springDataRepository.deleteAll()
    }

    private fun write() {
        outboxWriter.write(
            envelope = envelope,
            aggregateType = "order",
            aggregateId = orderId.toString(),
            exchange = "inventory.events",
            routingKey = "reservations.expired",
        )
    }

    @Test
    fun `should keep the row as pending when the transaction commits`() {
        TransactionTemplate(transactionManager).executeWithoutResult { write() }

        val row = assertNotNull(springDataRepository.findByIdOrNull(envelope.messageId))
        assertEquals("order", row.aggregateType)
        assertEquals(orderId.toString(), row.aggregateId)
        assertEquals("inventory.events", row.exchange)
        assertEquals("reservations.expired", row.routingKey)
        assertEquals(OutboxStatus.PENDING, row.status)
        assertEquals(0, row.attempts)
        assertEquals(envelope.occurredAt, row.createdAt)
        assertNull(row.sentAt)
    }

    @Test
    fun `should store the whole envelope as the payload`() {
        TransactionTemplate(transactionManager).executeWithoutResult { write() }

        val row = assertNotNull(springDataRepository.findByIdOrNull(envelope.messageId))
        val json = jsonMapper.readTree(row.payload)
        assertEquals(envelope.messageId.toString(), json.get("messageId").asString())
        assertEquals("inventory.reservations-expired.v1", json.get("type").asString())
        assertEquals(1, json.get("version").asInt())
        assertEquals(envelope.correlationId.toString(), json.get("correlationId").asString())
        assertEquals("inventory", json.get("producer").asString())
        assertEquals(orderId.toString(), json.get("payload").get("orderId").asString())
    }

    @Test
    fun `should leave no row when the transaction rolls back`() {
        assertFailsWith<IllegalStateException> {
            TransactionTemplate(transactionManager).executeWithoutResult {
                write()
                error("the use case fails after writing to the outbox")
            }
        }

        assertEquals(0, springDataRepository.count())
    }

    @Test
    fun `should refuse to write without a transaction`() {
        assertFailsWith<IllegalTransactionStateException> { write() }

        assertEquals(0, springDataRepository.count())
    }
}
