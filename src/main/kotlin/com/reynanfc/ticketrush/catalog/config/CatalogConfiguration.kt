package com.reynanfc.ticketrush.catalog.config

import com.reynanfc.ticketrush.catalog.api.query.PurchasableLotQuery
import com.reynanfc.ticketrush.catalog.application.port.`in`.command.AddLotCommand
import com.reynanfc.ticketrush.catalog.application.port.`in`.command.AddSectorCommand
import com.reynanfc.ticketrush.catalog.application.port.`in`.command.CreateEventCommand
import com.reynanfc.ticketrush.catalog.application.port.`in`.command.PublishEventCommand
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.AddLotUseCase
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.AddSectorUseCase
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.CreateEventUseCase
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.PublishEventUseCase
import com.reynanfc.ticketrush.catalog.application.port.out.EventPublishedNotifier
import com.reynanfc.ticketrush.catalog.application.port.out.EventRepository
import com.reynanfc.ticketrush.catalog.application.service.AddLotService
import com.reynanfc.ticketrush.catalog.application.service.AddSectorService
import com.reynanfc.ticketrush.catalog.application.service.CreateEventService
import com.reynanfc.ticketrush.catalog.application.service.PublishEventService
import com.reynanfc.ticketrush.catalog.application.service.PurchasableLotQueryService
import com.reynanfc.ticketrush.catalog.domain.model.Event
import com.reynanfc.ticketrush.catalog.domain.model.Lot
import com.reynanfc.ticketrush.catalog.domain.model.Sector
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock

// Wires the catalog use cases into Spring, outside the core, so the services stay free of annotations.
// Each use case runs in one transaction (#18): an object expression wraps the service in TransactionTemplate,
// the same decorator idea as TransactionalReserveTicketsUseCase without one class per use case.
@Configuration
class CatalogConfiguration {

    @Bean
    fun createEventUseCase(
        eventRepository: EventRepository,
        transactionTemplate: TransactionTemplate,
    ): CreateEventUseCase {
        val service = CreateEventService(eventRepository)
        return object : CreateEventUseCase {
            override fun create(command: CreateEventCommand): Event =
                transactionTemplate.execute { service.create(command) }!!
        }
    }

    @Bean
    fun addSectorUseCase(
        eventRepository: EventRepository,
        transactionTemplate: TransactionTemplate,
    ): AddSectorUseCase {
        val service = AddSectorService(eventRepository)
        return object : AddSectorUseCase {
            override fun addSector(command: AddSectorCommand): Sector =
                transactionTemplate.execute { service.addSector(command) }!!
        }
    }

    @Bean
    fun addLotUseCase(
        eventRepository: EventRepository,
        transactionTemplate: TransactionTemplate,
    ): AddLotUseCase {
        val service = AddLotService(eventRepository)
        return object : AddLotUseCase {
            override fun addLot(command: AddLotCommand): Lot =
                transactionTemplate.execute { service.addLot(command) }!!
        }
    }

    @Bean
    fun publishEventUseCase(
        eventRepository: EventRepository,
        eventPublishedNotifier: EventPublishedNotifier,
        transactionTemplate: TransactionTemplate,
    ): PublishEventUseCase {
        val service = PublishEventService(eventRepository, eventPublishedNotifier)
        return object : PublishEventUseCase {
            override fun publish(command: PublishEventCommand): Event =
                transactionTemplate.execute { service.publish(command) }!!
        }
    }

    /**
     * The query other modules call (#32). No TransactionTemplate: it only reads, and the repository's
     * findByLotIds already runs in a read-only transaction. When the order calls it, it joins the order's transaction.
     */
    @Bean
    fun purchasableLotQuery(eventRepository: EventRepository, clock: Clock): PurchasableLotQuery =
        PurchasableLotQueryService(eventRepository, clock)
}
