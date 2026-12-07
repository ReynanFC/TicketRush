package com.reynanfc.ticketrush.catalog.fakes

import com.reynanfc.ticketrush.catalog.application.port.out.EventRepository
import com.reynanfc.ticketrush.catalog.domain.model.Event
import java.util.UUID

// Fake adapter for the EventRepository port: keeps events in memory, no database.
class InMemoryEventRepository : EventRepository {

    private val events = mutableMapOf<UUID, Event>()

    override fun save(event: Event) {
        events[event.id] = event
    }

    override fun findById(id: UUID): Event? = events[id]

    override fun findByLotIds(lotIds: Set<UUID>): List<Event> =
        events.values.filter { event -> event.sectors.any { sector -> sector.lots.any { it.id in lotIds } } }

    // Test-only helper, not part of the port.
    fun count(): Int = events.size
}
