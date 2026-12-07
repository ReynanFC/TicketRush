package com.reynanfc.ticketrush.catalog.application.service

import com.reynanfc.ticketrush.catalog.api.query.PurchasableLot
import com.reynanfc.ticketrush.catalog.domain.model.Event
import com.reynanfc.ticketrush.catalog.fakes.InMemoryEventRepository
import com.reynanfc.ticketrush.catalog.fixtures.EventFixtures.anEvent
import com.reynanfc.ticketrush.catalog.fixtures.LotFixtures.LOT_ENDS_AT
import com.reynanfc.ticketrush.catalog.fixtures.LotFixtures.LOT_STARTS_AT
import com.reynanfc.ticketrush.catalog.fixtures.LotFixtures.aLot
import com.reynanfc.ticketrush.catalog.fixtures.SectorFixtures.aSector
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit tests for [PurchasableLotQueryService], with the in-memory repository:
 * - each requested lot comes back with its event, sector, price and sales window;
 * - `eventPublished` follows the event's status;
 * - only the requested lots come back, even when their sector or event has others;
 * - lots of different events come back together;
 * - an unknown lot is absent, not an error.
 *
 * The database query behind `findByLotIds` is tested in `JpaEventRepositoryTest`.
 */
class PurchasableLotQueryServiceTest {

    private val repository = InMemoryEventRepository()
    private val service = PurchasableLotQueryService(repository)

    private fun save(event: Event): Event = event.also { repository.save(it) }

    @Test
    fun `should return the lot with its event, sector, price and sales window`() {
        val lot = aLot(priceCents = 15_000)
        val sector = aSector(name = "Pista", lots = listOf(lot))
        val event = save(anEvent().apply { addSector(sector) })

        val result = service.findLots(setOf(lot.id))

        assertEquals(
            listOf(
                PurchasableLot(
                    lotId = lot.id,
                    sectorId = sector.id,
                    eventId = event.id,
                    eventPublished = false,
                    priceCents = 15_000,
                    salesStartsAt = LOT_STARTS_AT,
                    salesEndsAt = LOT_ENDS_AT,
                ),
            ),
            result,
        )
    }

    @Test
    fun `should mark the lot of a published event`() {
        val lot = aLot()
        save(anEvent().apply {
            addSector(aSector(lots = listOf(lot)))
            publish()
        })

        val result = service.findLots(setOf(lot.id))

        assertTrue(result.single().eventPublished)
    }

    @Test
    fun `should return only the requested lots`() {
        val wanted = aLot(name = "1º lote", sortOrder = 1)
        val other = aLot(name = "2º lote", sortOrder = 2, startsAt = LOT_ENDS_AT, endsAt = LOT_ENDS_AT.plusSeconds(3600))
        val camarote = aLot(name = "Camarote")
        save(anEvent().apply {
            addSector(aSector(name = "Pista", lots = listOf(wanted, other)))
            addSector(aSector(name = "Camarote", lots = listOf(camarote)))
        })

        val result = service.findLots(setOf(wanted.id))

        assertEquals(listOf(wanted.id), result.map { it.lotId })
    }

    /** The order rejects this later (one event per order, ADR 0005); the query just answers what was asked. */
    @Test
    fun `should return lots of different events together`() {
        val festivalLot = aLot()
        val showLot = aLot()
        val festival = save(anEvent(name = "Festival").apply { addSector(aSector(lots = listOf(festivalLot))) })
        val show = save(anEvent(name = "Show").apply { addSector(aSector(lots = listOf(showLot))) })

        val result = service.findLots(setOf(festivalLot.id, showLot.id))

        assertEquals(
            mapOf(festivalLot.id to festival.id, showLot.id to show.id),
            result.associate { it.lotId to it.eventId },
        )
    }

    @Test
    fun `should leave out a lot that does not exist`() {
        val lot = aLot()
        save(anEvent().apply { addSector(aSector(lots = listOf(lot))) })

        val result = service.findLots(setOf(lot.id, UUID.randomUUID()))

        assertEquals(listOf(lot.id), result.map { it.lotId })
    }

    @Test
    fun `should return nothing for no lots`() {
        assertTrue(service.findLots(emptySet()).isEmpty())
    }
}
