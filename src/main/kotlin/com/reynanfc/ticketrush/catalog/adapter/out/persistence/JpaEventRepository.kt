package com.reynanfc.ticketrush.catalog.adapter.out.persistence

import com.reynanfc.ticketrush.catalog.adapter.out.persistence.mapper.EventPersistenceMapper
import com.reynanfc.ticketrush.catalog.adapter.out.persistence.repository.SpringDataEventRepository
import com.reynanfc.ticketrush.catalog.application.port.out.EventRepository
import com.reynanfc.ticketrush.catalog.domain.model.Event
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import java.util.UUID
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional

// Output adapter: implements the core's EventRepository port with JPA.
@Repository
class JpaEventRepository(
    private val springDataRepository: SpringDataEventRepository,
    private val entityManager: EntityManager,
) : EventRepository {

    // Optimistic lock on the whole aggregate (#18). merge() rejects a copy read with an older version, and
    // OPTIMISTIC_FORCE_INCREMENT raises the event's version even when only a sector or lot changed.
    // A new event (version null) is just inserted: there is nothing to conflict with yet.
    // Flushing here makes a conflict surface inside save(), as OptimisticLockingFailureException.
    @Transactional
    override fun save(event: Event) {
        val managedEntity = springDataRepository.save(EventPersistenceMapper.toEntity(event))
        if (event.version != null) {
            entityManager.lock(managedEntity, LockModeType.OPTIMISTIC_FORCE_INCREMENT)
        }
        entityManager.flush()
    }

    @Transactional(readOnly = true)
    override fun findById(id: UUID): Event? {
        return springDataRepository.findByIdOrNull(id)
            ?.let(EventPersistenceMapper::toDomain)
    }

    /** Maps inside the transaction: sectors and lots are lazy, and open-in-view is off. */
    @Transactional(readOnly = true)
    override fun findByLotIds(lotIds: Set<UUID>): List<Event> {
        if (lotIds.isEmpty()) return emptyList()
        return springDataRepository.findAllByLotIds(lotIds).map(EventPersistenceMapper::toDomain)
    }
}
