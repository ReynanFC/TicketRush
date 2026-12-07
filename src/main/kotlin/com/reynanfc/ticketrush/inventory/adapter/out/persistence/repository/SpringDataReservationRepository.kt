package com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository

import com.reynanfc.ticketrush.inventory.adapter.out.persistence.entity.ReservationEntity
import jakarta.persistence.LockModeType
import jakarta.persistence.QueryHint
import org.hibernate.cfg.AvailableSettings
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints
import java.util.UUID

// Spring Data's repository, used only inside this adapter. The core never sees it.
interface SpringDataReservationRepository : JpaRepository<ReservationEntity, UUID> {

    /** Same lock and timeout as SpringDataLotStockRepository.findByIdWithLock. ORDER BY: rows are locked in lotId order. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(QueryHint(name = AvailableSettings.JAKARTA_LOCK_TIMEOUT, value = "3000"))
    @Query("SELECT r FROM ReservationEntity r WHERE r.orderId = :orderId ORDER BY r.lotId")
    fun findByOrderIdWithLock(orderId: UUID): List<ReservationEntity>
}
