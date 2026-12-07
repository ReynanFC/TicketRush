package com.reynanfc.ticketrush.catalog.application.service

import com.reynanfc.ticketrush.catalog.api.query.PurchasableLot
import com.reynanfc.ticketrush.catalog.api.query.PurchasableLotQuery
import com.reynanfc.ticketrush.catalog.application.port.out.EventRepository
import com.reynanfc.ticketrush.catalog.domain.model.Event
import com.reynanfc.ticketrush.catalog.domain.model.Lot
import com.reynanfc.ticketrush.catalog.domain.model.Sector
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Instant
import java.util.UUID

/**
 * Answers [PurchasableLotQuery] from the Event aggregates. Read only: it never saves.
 *
 * Translates the catalog's model (Event → Sector → Lot) into the public [PurchasableLot]: the domain classes
 * never leave the catalog. Whether a lot is on sale is decided here, at the moment of the query, with the
 * domain's own rules, so the order never repeats them.
 */
class PurchasableLotQueryService(
    private val eventRepository: EventRepository,
    private val clock: Clock,
) : PurchasableLotQuery {

    override fun findLots(lotIds: Set<UUID>): List<PurchasableLot> {
        log.debug("Finding lots for purchase: lotIds={}", lotIds)

        val now = Instant.now(clock)
        val events = eventRepository.findByLotIds(lotIds)

        val lots = events.flatMap { event ->
            event.sectors.flatMap { sector ->
                sector.lots
                    .filter { lot -> lot.id in lotIds }
                    .map { lot -> toPurchasableLot(event, sector, lot, now) }
            }
        }

        log.debug(
            "Lots found for purchase: requested={}, found={}, missing={}, notOnSale={}, events={}",
            lotIds.size,
            lots.size,
            lotIds - lots.map { it.lotId }.toSet(),
            lots.count { !it.onSale },
            events.size,
        )
        return lots
    }

    private fun toPurchasableLot(event: Event, sector: Sector, lot: Lot, now: Instant) = PurchasableLot(
        lotId = lot.id,
        sectorId = sector.id,
        eventId = event.id,
        priceCents = lot.priceCents,
        onSale = event.isPublished() && lot.isOnSaleAt(now),
    )

    companion object {
        private val log = LoggerFactory.getLogger(PurchasableLotQueryService::class.java)
    }
}
