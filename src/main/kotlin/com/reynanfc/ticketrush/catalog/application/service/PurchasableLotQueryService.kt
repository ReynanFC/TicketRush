package com.reynanfc.ticketrush.catalog.application.service

import com.reynanfc.ticketrush.catalog.api.query.PurchasableLot
import com.reynanfc.ticketrush.catalog.api.query.PurchasableLotQuery
import com.reynanfc.ticketrush.catalog.application.port.out.EventRepository
import com.reynanfc.ticketrush.catalog.domain.model.Event
import com.reynanfc.ticketrush.catalog.domain.model.Lot
import com.reynanfc.ticketrush.catalog.domain.model.Sector
import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * Answers [PurchasableLotQuery] from the Event aggregates. Read only: it never saves.
 *
 * Translates the catalog's model (Event → Sector → Lot) into the public [PurchasableLot]: the domain classes
 * never leave the catalog.
 */
class PurchasableLotQueryService(
    private val eventRepository: EventRepository,
) : PurchasableLotQuery {

    override fun findLots(lotIds: Set<UUID>): List<PurchasableLot> {
        log.debug("Finding lots for purchase: lotIds={}", lotIds)

        val events = eventRepository.findByLotIds(lotIds)

        val lots = events.flatMap { event ->
            event.sectors.flatMap { sector ->
                sector.lots
                    .filter { lot -> lot.id in lotIds }
                    .map { lot -> toPurchasableLot(event, sector, lot) }
            }
        }

        log.debug(
            "Lots found for purchase: requested={}, found={}, missing={}, unpublished={}, events={}",
            lotIds.size,
            lots.size,
            lotIds - lots.map { it.lotId }.toSet(),
            lots.count { !it.eventPublished },
            events.size,
        )
        return lots
    }

    private fun toPurchasableLot(event: Event, sector: Sector, lot: Lot) = PurchasableLot(
        lotId = lot.id,
        sectorId = sector.id,
        eventId = event.id,
        eventPublished = event.isPublished(),
        priceCents = lot.priceCents,
        salesStartsAt = lot.startsAt,
        salesEndsAt = lot.endsAt,
    )

    companion object {
        private val log = LoggerFactory.getLogger(PurchasableLotQueryService::class.java)
    }
}
