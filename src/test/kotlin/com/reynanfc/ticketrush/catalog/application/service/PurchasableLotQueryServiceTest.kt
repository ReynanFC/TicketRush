package com.reynanfc.ticketrush.catalog.application.service

import com.reynanfc.ticketrush.catalog.api.query.PurchasableLot
import com.reynanfc.ticketrush.catalog.domain.model.Event
import com.reynanfc.ticketrush.catalog.domain.model.Lot
import com.reynanfc.ticketrush.catalog.fakes.InMemoryEventRepository
import com.reynanfc.ticketrush.catalog.fixtures.EventFixtures.anEvent
import com.reynanfc.ticketrush.catalog.fixtures.LotFixtures.LOT_ENDS_AT
import com.reynanfc.ticketrush.catalog.fixtures.LotFixtures.LOT_STARTS_AT
import com.reynanfc.ticketrush.catalog.fixtures.LotFixtures.aLot
import com.reynanfc.ticketrush.catalog.fixtures.SectorFixtures.aSector
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Unit tests for [PurchasableLotQueryService], with the in-memory repository and a fixed clock:
 * - each requested lot comes back with its event, sector and price;
 * - `onSale` is true only for a published event inside the lot's sales window, start included and end excluded;
 * - only the requested lots come back, even when their sector or event has others;
 * - lots of different events come back together;
 * - an unknown lot is absent, not an error.
 *
 * The database query behind `findByLotIds` is tested in `JpaEventRepositoryTest`.
 */
class PurchasableLotQueryServiceTest {

    private companion object {
        /** Inside the default lot window of LotFixtures (2026-12-01 to 2026-12-10). */
        val NOW: Instant = Instant.parse("2026-12-05T18:00:00Z")
    }

    private val repository = InMemoryEventRepository()
    private val service = serviceAt(NOW)

    private fun serviceAt(now: Instant) = PurchasableLotQueryService(repository, Clock.fixed(now, ZoneOffset.UTC))

    /** A published event with [lot] in its only sector. */
    private fun savePublished(lot: Lot): Event = save(anEvent().apply {
        addSector(aSector(lots = listOf(lot)))
        publish()
    })

    private fun save(event: Event): Event = event.also { repository.save(it) }

    @Test
    fun `should return the lot with its event, sector and price`() {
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
                    priceCents = 15_000,
                    onSale = false,
                ),
            ),
            result,
        )
    }

    @Test
    fun `should put the lot of a published event on sale inside its window`() {
        val lot = aLot()
        savePublished(lot)

        assertTrue(service.findLots(setOf(lot.id)).single().onSale)
    }

    @Test
    fun `should not put the lot of a draft event on sale`() {
        val lot = aLot()
        save(anEvent().apply { addSector(aSector(lots = listOf(lot))) })

        assertFalse(service.findLots(setOf(lot.id)).single().onSale)
    }

    @Test
    fun `should not put a lot on sale before its window`() {
        val lot = aLot()
        savePublished(lot)

        assertFalse(serviceAt(LOT_STARTS_AT.minusSeconds(1)).findLots(setOf(lot.id)).single().onSale)
    }

    /** The window is [start, end), like Lot.isOnSaleAt. */
    @Test
    fun `should put a lot on sale at the start of its window but not at the end`() {
        val lot = aLot()
        savePublished(lot)

        assertTrue(serviceAt(LOT_STARTS_AT).findLots(setOf(lot.id)).single().onSale)
        assertFalse(serviceAt(LOT_ENDS_AT).findLots(setOf(lot.id)).single().onSale)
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
