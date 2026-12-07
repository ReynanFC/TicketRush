package com.reynanfc.ticketrush.catalog.adapter.out.persistence.repository

import com.reynanfc.ticketrush.catalog.adapter.out.persistence.entity.EventEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.util.UUID

// Spring Data's repository, used only inside this adapter. The core never sees it.
interface SpringDataEventRepository : JpaRepository<EventEntity, UUID> {

    /** DISTINCT: an event with two of the requested lots would otherwise come back twice from the joins. */
    @Query("SELECT DISTINCT e FROM EventEntity e JOIN e.sectors s JOIN s.lots l WHERE l.id IN :lotIds")
    fun findAllByLotIds(lotIds: Collection<UUID>): List<EventEntity>
}
