package com.reynanfc.ticketrush.order.adapter.out.persistence

import com.reynanfc.ticketrush.order.adapter.out.persistence.entity.OrderEntity
import com.reynanfc.ticketrush.order.adapter.out.persistence.mapper.OrderPersistenceMapper
import com.reynanfc.ticketrush.order.adapter.out.persistence.repository.SpringDataOrderRepository
import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.domain.model.Order
import jakarta.persistence.EntityManager
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Output adapter: implements the core's [OrderRepository] port with JPA.
 */
@Repository
class JpaOrderRepository(
    private val springDataRepository: SpringDataOrderRepository,
    private val entityManager: EntityManager,
) : OrderRepository {

    /**
     * Saves the order with a plain optimistic lock. The `@Version` on [OrderEntity] is enough: the only thing
     * that changes after [Order.place] is the status, in the same row as the version.
     * No `OPTIMISTIC_FORCE_INCREMENT` (unlike `JpaEventRepository`): it would raise the version even when nothing
     * changed, such as after an ignored event, and turn a harmless save into a false conflict for a concurrent request.
     *
     * The flush sends the UPDATE now, so a stale copy fails inside save(), as `OptimisticLockingFailureException`.
     */
    @Transactional
    override fun save(order: Order) {
        springDataRepository.save(OrderPersistenceMapper.toEntity(order))
        entityManager.flush()
    }

    /** Maps inside the transaction: the items are lazy, and open-in-view is off. */
    @Transactional(readOnly = true)
    override fun findById(id: UUID): Order? {
        return springDataRepository.findByIdOrNull(id)?.let(OrderPersistenceMapper::toDomain)
    }
}
