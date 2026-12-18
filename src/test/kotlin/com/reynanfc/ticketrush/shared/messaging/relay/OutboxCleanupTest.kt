package com.reynanfc.ticketrush.shared.messaging.relay

import com.reynanfc.ticketrush.TestcontainersConfiguration
import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.entity.OutboxStatus
import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.repository.SpringDataOutboxRepository
import com.reynanfc.ticketrush.shared.messaging.fixtures.OutboxFixtures.NOW
import com.reynanfc.ticketrush.shared.messaging.fixtures.OutboxFixtures.anOutboxRow
import org.junit.jupiter.api.AfterEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.context.annotation.Import
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Duration
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

/** [OutboxCleanup] against a real Postgres: only old SENT rows go away. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration::class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OutboxCleanupTest {

    @Autowired
    private lateinit var outboxRepository: SpringDataOutboxRepository

    private val retention = Duration.ofDays(7)

    @AfterEach
    fun cleanUp() {
        outboxRepository.deleteAll()
    }

    @Test
    fun `should delete only sent messages older than the retention`() {
        val old = NOW.minus(retention).minusSeconds(1)
        val recent = NOW.minus(retention).plusSeconds(1)
        outboxRepository.save(anOutboxRow(status = OutboxStatus.SENT, createdAt = old, sentAt = old))
        val recentSent = outboxRepository.save(anOutboxRow(status = OutboxStatus.SENT, createdAt = old, sentAt = recent))
        val oldPending = outboxRepository.save(anOutboxRow(createdAt = old))
        val oldFailed = outboxRepository.save(anOutboxRow(status = OutboxStatus.FAILED, attempts = 10, createdAt = old))

        val deleted = OutboxCleanup(outboxRepository, Clock.fixed(NOW, ZoneOffset.UTC), retention).purge()

        assertEquals(1, deleted)
        assertEquals(setOf(recentSent.id, oldPending.id, oldFailed.id), outboxRepository.findAll().map { it.id }.toSet())
    }
}
