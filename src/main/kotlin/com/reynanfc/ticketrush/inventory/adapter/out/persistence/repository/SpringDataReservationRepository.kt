package com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository

import com.reynanfc.ticketrush.inventory.adapter.out.persistence.entity.ReservationEntity
import jakarta.persistence.LockModeType
import jakarta.persistence.QueryHint
import org.hibernate.cfg.AvailableSettings
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints
import java.time.Instant
import java.util.UUID

// Spring Data's repository, used only inside this adapter. The core never sees it.
interface SpringDataReservationRepository : JpaRepository<ReservationEntity, UUID> {

    /** Same lock and timeout as SpringDataLotStockRepository.findByIdWithLock. ORDER BY: rows are locked in lotId order. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(QueryHint(name = AvailableSettings.JAKARTA_LOCK_TIMEOUT, value = "3000"))
    @Query("SELECT r FROM ReservationEntity r WHERE r.orderId = :orderId ORDER BY r.lotId")
    fun findByOrderIdWithLock(orderId: UUID): List<ReservationEntity>

    /**
     * Native SQL on purpose: SKIP LOCKED is Postgres syntax, and spelling it out shows exactly what the sweep does.
     * No lock timeout hint: SKIP LOCKED never waits. ORDER BY expires_at: the oldest go first, and Postgres walks the
     * partial index of V5 already in that order and stops at the limit, instead of sorting every due row.
     */
    @Query(
        value = """
            SELECT * FROM reservations
            WHERE status = 'PENDING' AND expires_at <= :now
            ORDER BY expires_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
        """,
        nativeQuery = true,
    )
    fun findDueWithSkipLocked(now: Instant, limit: Int): List<ReservationEntity>
}
