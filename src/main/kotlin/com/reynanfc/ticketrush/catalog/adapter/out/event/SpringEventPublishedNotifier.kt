package com.reynanfc.ticketrush.catalog.adapter.out.event

import com.reynanfc.ticketrush.catalog.api.event.CatalogEventPublished
import com.reynanfc.ticketrush.catalog.application.port.out.EventPublishedNotifier
import com.reynanfc.ticketrush.catalog.domain.model.Event
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component

// Output adapter: turns the domain Event into the CatalogEventPublished contract and hands it to Spring.
// Listeners run synchronously, in the caller's thread and transaction (ADR 0003).
@Component
class SpringEventPublishedNotifier(
    private val applicationEventPublisher: ApplicationEventPublisher,
) : EventPublishedNotifier {

    override fun notifyPublished(event: Event) {

        val publishedLots = event.sectors.flatMap { sector ->
            sector.lots.map { lot ->
                CatalogEventPublished.PublishedLot(
                    lotId = lot.id,
                    sectorId = sector.id,
                    quantity = lot.quantity
                )
            }
        }

        val catalogEvent = CatalogEventPublished(
            eventId = event.id,
            lots = publishedLots
        )

        applicationEventPublisher.publishEvent(catalogEvent)
    }
}
