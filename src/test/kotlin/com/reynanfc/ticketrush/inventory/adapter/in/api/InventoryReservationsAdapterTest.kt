package com.reynanfc.ticketrush.inventory.adapter.`in`.api

import com.reynanfc.ticketrush.inventory.api.InventoryReservations
import com.reynanfc.ticketrush.inventory.api.ReservationsNotConfirmableException
import com.reynanfc.ticketrush.inventory.api.ReservationsNotReleasableException
import com.reynanfc.ticketrush.inventory.api.StockUnavailableException
import com.reynanfc.ticketrush.inventory.application.service.ConfirmReservationsService
import com.reynanfc.ticketrush.inventory.application.service.ReleaseReservationsService
import com.reynanfc.ticketrush.inventory.application.service.ReserveTicketsService
import com.reynanfc.ticketrush.inventory.domain.enums.ReservationStatus
import com.reynanfc.ticketrush.inventory.domain.exception.InvalidReservationTransitionException
import com.reynanfc.ticketrush.inventory.fakes.InMemoryLotStockRepository
import com.reynanfc.ticketrush.inventory.fakes.InMemoryReservationRepository
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_SECTOR_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.aLotStock
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.ORDER_ID
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.aReservation
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/**
 * Unit tests for [InventoryReservationsAdapter], with the real services over in-memory repositories:
 * - the public calls reach the use cases (reserve, confirm, release by order);
 * - the internal exceptions the caller reacts to come out as the public ones of `inventory.api`,
 *   with the original kept as the cause.
 *
 * Joining the caller's transaction is tested in `InventoryReservationsTransactionTest`, with Postgres.
 */
class InventoryReservationsAdapterTest {

    private val lotStockRepository = InMemoryLotStockRepository()
    private val reservationRepository = InMemoryReservationRepository()
    private val adapter = InventoryReservationsAdapter(
        reserveTickets = ReserveTicketsService(
            lotStockRepository,
            reservationRepository,
            Clock.fixed(Instant.parse("2026-12-05T18:00:00Z"), ZoneOffset.UTC),
        ),
        confirmReservations = ConfirmReservationsService(reservationRepository),
        releaseReservations = ReleaseReservationsService(reservationRepository, lotStockRepository),
    )

    private fun available(lotId: UUID) = assertNotNull(lotStockRepository.findByLotId(lotId)).available

    @Test
    fun `should reserve every item of the order`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100))
        lotStockRepository.save(aLotStock(lotId = OTHER_LOT_ID, sectorId = OTHER_SECTOR_ID, total = 100))

        adapter.reserve(
            ORDER_ID,
            listOf(InventoryReservations.Item(LOT_ID, 3), InventoryReservations.Item(OTHER_LOT_ID, 1)),
        )

        assertEquals(97, available(LOT_ID))
        assertEquals(99, available(OTHER_LOT_ID))
    }

    @Test
    fun `should turn a lack of stock into the public exception`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100, available = 2))

        val exception = assertFailsWith<StockUnavailableException> {
            adapter.reserve(ORDER_ID, listOf(InventoryReservations.Item(LOT_ID, 3)))
        }

        assertEquals(LOT_ID, exception.lotId)
        assertEquals(3, exception.requested)
        assertEquals(2, exception.available)
    }

    @Test
    fun `should confirm the reservations of the order`() {
        reservationRepository.save(aReservation())

        adapter.confirm(ORDER_ID)

        assertEquals(ReservationStatus.CONFIRMED, reservationRepository.findByOrderId(ORDER_ID).single().status)
    }

    @Test
    fun `should turn a late confirmation into the public exception`() {
        reservationRepository.save(aReservation(status = ReservationStatus.EXPIRED))

        val exception = assertFailsWith<ReservationsNotConfirmableException> { adapter.confirm(ORDER_ID) }

        assertEquals(ORDER_ID, exception.orderId)
        assertIs<InvalidReservationTransitionException>(exception.cause)
    }

    @Test
    fun `should release the reservations of the order`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100, available = 98))
        reservationRepository.save(aReservation(lotId = LOT_ID, quantity = 2))

        adapter.release(ORDER_ID)

        assertEquals(100, available(LOT_ID))
    }

    @Test
    fun `should turn releasing a sold reservation into the public exception`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100, available = 98))
        reservationRepository.save(aReservation(lotId = LOT_ID, quantity = 2, status = ReservationStatus.CONFIRMED))

        val exception = assertFailsWith<ReservationsNotReleasableException> { adapter.release(ORDER_ID) }

        assertEquals(ORDER_ID, exception.orderId)
        assertIs<InvalidReservationTransitionException>(exception.cause)
        assertEquals(98, available(LOT_ID))
    }
}
