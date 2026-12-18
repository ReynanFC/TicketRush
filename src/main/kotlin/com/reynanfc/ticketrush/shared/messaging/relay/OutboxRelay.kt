package com.reynanfc.ticketrush.shared.messaging.relay

import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.entity.OutboxStatus
import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.repository.SpringDataOutboxRepository
import org.slf4j.LoggerFactory
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock

/**
 * Takes PENDING rows from the outbox and hands them to the broker (#58, ADR 0007, MODELAGEM.md section 6.4).
 *
 * One run is one transaction: lock a batch with SKIP LOCKED, publish it, wait for the confirms, mark the rows,
 * commit. The lock is what keeps two relays (two instances of the app) from publishing the same row at the same
 * time. Delivery is still at least once: if the app dies after the confirm and before the commit, the rows go
 * back to PENDING and are published again, and the consumer dedupes them (#60).
 *
 * Infrastructure, not a use case: it works on [com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.entity.OutboxEntity]
 * directly, because the outbox has no domain.
 */
class OutboxRelay(
    private val outboxRepository: SpringDataOutboxRepository,
    private val messagePublisher: MessagePublisher,
    private val transactionTemplate: TransactionTemplate,
    private val clock: Clock,
    private val batchSize: Int,
    private val maxAttempts: Int,
) {

    /** @return how many messages became SENT in this run. */
    fun publishPending(): Int = transactionTemplate.execute {
        val rows = outboxRepository.findPendingWithSkipLocked(batchSize)
        if (rows.isEmpty()) return@execute 0

        log.debug("Outbox relay picked count={}", rows.size)

        val confirmedIds = messagePublisher.publish(
            rows.map { OutgoingMessage(it.id, it.exchange, it.routingKey, it.payload) },
        )

        val now = clock.instant()

        rows.forEach { row ->
            row.attempts++

            when {
                row.id in confirmedIds -> {
                    row.status = OutboxStatus.SENT
                    row.sentAt = now
                }

                row.attempts >= maxAttempts -> {
                    row.status = OutboxStatus.FAILED
                    log.error(
                        "Outbox message failed id={} attempts={} exchange={} routingKey={}",
                        row.id, row.attempts, row.exchange, row.routingKey,
                    )
                }

                else -> log.warn("Outbox message not confirmed id={} attempts={}", row.id, row.attempts)
            }
        }

        outboxRepository.saveAll(rows)
        log.info("Outbox relay sent={} picked={}", confirmedIds.size, rows.size)

        confirmedIds.size
    }

    companion object {
        private val log = LoggerFactory.getLogger(OutboxRelay::class.java)
    }
}
