package com.reynanfc.ticketrush.inventory.application.service

import com.reynanfc.ticketrush.inventory.domain.enums.ReservationStatus
import com.reynanfc.ticketrush.inventory.domain.exception.InsufficientStockException
import com.reynanfc.ticketrush.inventory.domain.exception.LotStockNotFoundException
import com.reynanfc.ticketrush.inventory.fakes.InMemoryLotStockRepository
import com.reynanfc.ticketrush.inventory.fakes.InMemoryReservationRepository
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_SECTOR_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.aLotStock
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.ORDER_ID
import com.reynanfc.ticketrush.inventory.fixtures.ReserveTicketsCommandFixtures.aReserveTicketsCommand
import com.reynanfc.ticketrush.inventory.fixtures.ReserveTicketsCommandFixtures.anItem
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ReserveTicketsServiceTest {

    private val now = Instant.parse("2026-12-05T18:00:00Z")

    // A new instance per test (JUnit lifecycle), so each test starts with empty repositories.
    private val lotStockRepository = InMemoryLotStockRepository()
    private val reservationRepository = InMemoryReservationRepository()
    private val service = ReserveTicketsService(
        lotStockRepository,
        reservationRepository,
        Clock.fixed(now, ZoneOffset.UTC),
    )

    private fun saveBothLots(available: Int = 100, otherAvailable: Int = 100) {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100, available = available))
        lotStockRepository.save(
            aLotStock(lotId = OTHER_LOT_ID, sectorId = OTHER_SECTOR_ID, total = 100, available = otherAvailable),
        )
    }

    @Test
    fun `should take the tickets out of the saved stock`() {
        lotStockRepository.save(aLotStock(total = 100))

        service.reserve(aReserveTicketsCommand(items = listOf(anItem(quantity = 3))))

        val stock = assertNotNull(lotStockRepository.findByLotId(LOT_ID))
        assertEquals(97, stock.available)
    }

    @Test
    fun `should take the tickets out of every lot of the order`() {
        saveBothLots()

        service.reserve(
            aReserveTicketsCommand(
                items = listOf(anItem(lotId = LOT_ID, quantity = 3), anItem(lotId = OTHER_LOT_ID, quantity = 1)),
            ),
        )

        assertEquals(97, assertNotNull(lotStockRepository.findByLotId(LOT_ID)).available)
        assertEquals(99, assertNotNull(lotStockRepository.findByLotId(OTHER_LOT_ID)).available)
    }

    @Test
    fun `should save one pending reservation per lot for the order`() {
        saveBothLots()

        val reservations = service.reserve(
            aReserveTicketsCommand(
                items = listOf(anItem(lotId = LOT_ID, quantity = 3), anItem(lotId = OTHER_LOT_ID, quantity = 1)),
            ),
        )

        assertEquals(2, reservationRepository.count())
        val savedByLot = reservations
            .map { assertNotNull(reservationRepository.findById(it.id)) }
            .associateBy { it.lotId }
        assertEquals(setOf(LOT_ID, OTHER_LOT_ID), savedByLot.keys)
        assertTrue(savedByLot.values.all { it.orderId == ORDER_ID && it.status == ReservationStatus.PENDING })
        assertEquals(3, savedByLot.getValue(LOT_ID).quantity)
        assertEquals(1, savedByLot.getValue(OTHER_LOT_ID).quantity)
    }

    @Test
    fun `should hold every reservation for the reservation TTL`() {
        saveBothLots()

        val reservations = service.reserve(
            aReserveTicketsCommand(items = listOf(anItem(lotId = LOT_ID), anItem(lotId = OTHER_LOT_ID))),
        )

        assertTrue(reservations.all { it.expiresAt == now.plus(ReserveTicketsService.RESERVATION_TTL) })
    }

    @Test
    fun `should lock the lots in lotId order whatever the order of the items`() {
        saveBothLots()

        // OTHER_LOT_ID comes first in the command, but sorts after LOT_ID.
        service.reserve(
            aReserveTicketsCommand(items = listOf(anItem(lotId = OTHER_LOT_ID), anItem(lotId = LOT_ID))),
        )

        assertEquals(listOf(LOT_ID, OTHER_LOT_ID), lotStockRepository.lockedLotIds)
    }

    @Test
    fun `should reject an order without items`() {
        assertFailsWith<IllegalArgumentException> {
            service.reserve(aReserveTicketsCommand(items = emptyList()))
        }

        assertEquals(0, reservationRepository.count())
    }

    @Test
    fun `should reject an order with the same lot twice`() {
        lotStockRepository.save(aLotStock(total = 100))

        assertFailsWith<IllegalArgumentException> {
            service.reserve(
                aReserveTicketsCommand(items = listOf(anItem(lotId = LOT_ID), anItem(lotId = LOT_ID))),
            )
        }

        assertEquals(100, assertNotNull(lotStockRepository.findByLotId(LOT_ID)).available)
        assertEquals(0, reservationRepository.count())
        // Rejected before any lock is taken.
        assertTrue(lotStockRepository.lockedLotIds.isEmpty())
    }

    @Test
    fun `should save nothing when one of the lots has no stock`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100))
        val missingLotId = UUID.fromString("00000000-0000-0000-0000-00000000a999")

        val exception = assertFailsWith<LotStockNotFoundException> {
            service.reserve(
                aReserveTicketsCommand(items = listOf(anItem(lotId = LOT_ID), anItem(lotId = missingLotId))),
            )
        }

        assertEquals(missingLotId, exception.lotId)
        assertEquals(100, assertNotNull(lotStockRepository.findByLotId(LOT_ID)).available)
        assertEquals(0, reservationRepository.count())
    }

    @Test
    fun `should save nothing when one of the lots does not have enough tickets`() {
        // LOT_ID is reserved first (lotId order) and succeeds; OTHER_LOT_ID fails after it.
        saveBothLots(available = 100, otherAvailable = 2)

        assertFailsWith<InsufficientStockException> {
            service.reserve(
                aReserveTicketsCommand(
                    items = listOf(anItem(lotId = LOT_ID, quantity = 3), anItem(lotId = OTHER_LOT_ID, quantity = 3)),
                ),
            )
        }

        assertEquals(100, assertNotNull(lotStockRepository.findByLotId(LOT_ID)).available)
        assertEquals(2, assertNotNull(lotStockRepository.findByLotId(OTHER_LOT_ID)).available)
        assertEquals(0, reservationRepository.count())
    }
}
