package com.reynanfc.ticketrush.order.adapter.out.persistence

import com.reynanfc.ticketrush.order.adapter.out.persistence.entity.OrderEntity
import com.reynanfc.ticketrush.order.adapter.out.persistence.mapper.OrderPersistenceMapper
import com.reynanfc.ticketrush.order.adapter.out.persistence.repository.SpringDataOrderRepository
import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.domain.exception.ConcurrentOrderUpdateException
import com.reynanfc.ticketrush.order.domain.model.Order
import org.springframework.dao.OptimisticLockingFailureException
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
) : OrderRepository {

    /**
     * Saves the order with a plain optimistic lock. The `@Version` on [OrderEntity] is enough: the only thing
     * that changes after [Order.place] is the status, in the same row as the version.
     * No `OPTIMISTIC_FORCE_INCREMENT` (unlike `JpaEventRepository`): it would raise the version even when nothing
     * changed, such as after an ignored event, and turn a harmless save into a false conflict for a concurrent request.
     *
     * `saveAndFlush` sends the UPDATE now, so a stale copy fails inside save() and the row stays locked until the
     * transaction ends (#37: the order's version decides between pay and cancel).
     *
     * A stale copy can fail in two places: in the merge (the row was already newer when it was read here) or in the
     * flush (a concurrent request committed while this UPDATE waited for the row). Both must go through the Spring Data
     * proxy, which translates them into `OptimisticLockingFailureException`. A flush on the `EntityManager` would throw
     * the raw `jakarta.persistence.OptimisticLockException` instead, and the catch below would miss it.
     */
    @Transactional
    override fun save(order: Order) {
        try {
            springDataRepository.saveAndFlush(OrderPersistenceMapper.toEntity(order))
        } catch (e: OptimisticLockingFailureException) {
            throw ConcurrentOrderUpdateException(order.id, e)
        }
    }

    /** Maps inside the transaction: the items are lazy, and open-in-view is off. */
    @Transactional(readOnly = true)
    override fun findById(id: UUID): Order? {
        return springDataRepository.findByIdOrNull(id)?.let(OrderPersistenceMapper::toDomain)
    }
}
