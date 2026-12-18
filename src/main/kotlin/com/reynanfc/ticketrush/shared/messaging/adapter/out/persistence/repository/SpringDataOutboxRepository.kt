package com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.repository

import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.entity.OutboxEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

/** Spring Data's repository, used only by the outbox adapters and the relay. */
interface SpringDataOutboxRepository : JpaRepository<OutboxEntity, UUID> {

    /**
     * The relay's batch (#58), same pattern as SpringDataReservationRepository.findDueWithSkipLocked: two relays
     * running at once each take different rows, and neither waits for the other. The oldest go first, walking the
     * partial index of V7.
     *
     * MANDATORY: the lock lives until the caller's transaction ends, which must be after the rows are marked.
     * Without a transaction the lock would be released at once and the next relay could publish the same rows.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(
        value = """
            SELECT * FROM outbox
            WHERE status = 'PENDING'
            ORDER BY created_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
        """,
        nativeQuery = true,
    )
    fun findPendingWithSkipLocked(limit: Int): List<OutboxEntity>

    /** One DELETE for the whole cleanup, instead of loading the rows to delete them one by one. */
    @Transactional
    @Modifying
    @Query("DELETE FROM OutboxEntity o WHERE o.status = 'SENT' AND o.sentAt < :cutoff")
    fun deleteSentBefore(cutoff: Instant): Int
}
