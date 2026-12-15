package com.reynanfc.ticketrush.inventory.adapter.out.persistence

import com.reynanfc.ticketrush.inventory.adapter.out.persistence.mapper.InventoryPersistenceMapper
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository.SpringDataReservationRepository
import com.reynanfc.ticketrush.inventory.application.port.out.ReservationRepository
import com.reynanfc.ticketrush.inventory.domain.model.Reservation
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

// Output adapter: implements the core's ReservationRepository port with JPA.
@Repository
class JpaReservationRepository(
    private val springDataRepository: SpringDataReservationRepository,
) : ReservationRepository {

    @Transactional
    override fun save(reservation: Reservation) {
        springDataRepository.save(InventoryPersistenceMapper.toEntity(reservation))
    }

    @Transactional(readOnly = true)
    override fun findById(id: UUID): Reservation? {
        return springDataRepository.findByIdOrNull(id)
            ?.let(InventoryPersistenceMapper::toDomain)
    }

    /** MANDATORY, like JpaLotStockRepository.findByLotIdForReservation: no caller transaction, no lock. */
    @Transactional(propagation = Propagation.MANDATORY)
    override fun findByOrderIdForUpdate(orderId: UUID): List<Reservation> {
        return springDataRepository.findByOrderIdWithLock(orderId)
            .map(InventoryPersistenceMapper::toDomain)
    }

    /** MANDATORY, like [findByOrderIdForUpdate]: SKIP LOCKED only means something inside a transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    override fun findDueForUpdate(now: Instant, limit: Int): List<Reservation> {
        return springDataRepository.findDueWithSkipLocked(now, limit)
            .map(InventoryPersistenceMapper::toDomain)
    }

    /** REQUIRED, like [save]: a write needs no lock, so it may open its own transaction. */
    @Transactional
    override fun saveAll(reservations: List<Reservation>) {
        val entities = reservations.map(InventoryPersistenceMapper::toEntity)
        springDataRepository.saveAll(entities)
    }
}
