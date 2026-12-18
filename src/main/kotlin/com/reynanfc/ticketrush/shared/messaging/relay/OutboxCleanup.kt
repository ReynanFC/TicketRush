package com.reynanfc.ticketrush.shared.messaging.relay

import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.repository.SpringDataOutboxRepository
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Duration

/**
 * Deletes SENT rows older than [retention] (ADR 0007: the outbox table grows). PENDING and FAILED rows are kept:
 * the first still have to go out, the second need someone to look at them.
 */
class OutboxCleanup(
    private val outboxRepository: SpringDataOutboxRepository,
    private val clock: Clock,
    private val retention: Duration,
) {

    fun purge(): Int {
        val cutoff = clock.instant().minus(retention)
        val deleted = outboxRepository.deleteSentBefore(cutoff)
        log.info("Outbox cleanup deleted={} cutoff={}", deleted, cutoff)
        return deleted
    }

    companion object {
        private val log = LoggerFactory.getLogger(OutboxCleanup::class.java)
    }
}
