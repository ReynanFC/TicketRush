package com.reynanfc.ticketrush.catalog.application.port.out

import com.reynanfc.ticketrush.catalog.domain.model.Event
import java.util.UUID

interface EventRepository {

    fun save(event: Event)
    fun findById(id: UUID): Event?

    /** The events that own at least one of [lotIds], each with all its sectors and lots. */
    fun findByLotIds(lotIds: Set<UUID>): List<Event>
}