package com.reynanfc.ticketrush.order.adapter.out.persistence.repository

import com.reynanfc.ticketrush.order.adapter.out.persistence.entity.OrderEntity
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

/**
 * Spring Data's repository, used only inside this adapter. The core never sees it.
 */
interface SpringDataOrderRepository : JpaRepository<OrderEntity, UUID>{

    fun findByUserIdAndIdempotencyKey(userId: UUID, idempotencyKey: UUID): OrderEntity?
}
