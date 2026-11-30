package com.reynanfc.ticketrush.catalog.fakes

import com.reynanfc.ticketrush.catalog.application.port.out.EventPublishedNotifier
import com.reynanfc.ticketrush.catalog.domain.enums.EventStatus
import com.reynanfc.ticketrush.catalog.domain.model.Event
import java.util.UUID

// Fake adapter for the EventPublishedNotifier port: only remembers what it was told, no Spring.
class RecordingEventPublishedNotifier : EventPublishedNotifier {

    // Test-only, not part of the port: id and status of each event at the moment it was notified.
    val notified = mutableListOf<Pair<UUID, EventStatus>>()

    override fun notifyPublished(event: Event) {
        notified += event.id to event.status
    }
}
