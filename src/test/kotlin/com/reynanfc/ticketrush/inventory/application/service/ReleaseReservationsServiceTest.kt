package com.reynanfc.ticketrush.inventory.application.service

import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ReleaseReservationsCommand
import com.reynanfc.ticketrush.inventory.domain.enums.ReservationStatus
import com.reynanfc.ticketrush.inventory.domain.exception.InvalidReservationTransitionException
import com.reynanfc.ticketrush.inventory.domain.exception.LotStockNotFoundException
import com.reynanfc.ticketrush.inventory.fakes.InMemoryLotStockRepository
import com.reynanfc.ticketrush.inventory.fakes.InMemoryReservationRepository
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_SECTOR_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.aLotStock
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.ORDER_ID
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.aReservation
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

/**
 * Unit tests for [ReleaseReservationsService], with the in-memory repositories:
 * - every PENDING reservation of the order becomes RELEASED and its tickets go back to its lot;
 * - the lots are locked in lotId order (ADR 0005), whatever order the reservations were made in;
 * - releasing twice gives the tickets back once, and an EXPIRED reservation gives nothing back
 *   (the expiration already did);
 * - a CONFIRMED (sold) reservation is never given back;
 * - an order without reservations, or a reservation without stock, is an error.
 */
class ReleaseReservationsServiceTest {

    private val reservationRepository = InMemoryReservationRepository()
    private val lotStockRepository = InMemoryLotStockRepository()
    private val service = ReleaseReservationsService(reservationRepository, lotStockRepository)

    /** Two lots with 3 and 1 tickets held by the order: 97 and 99 left. */
    private fun saveTwoHeldLots(otherStatus: ReservationStatus = ReservationStatus.PENDING) {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100, available = 97))
        lotStockRepository.save(aLotStock(lotId = OTHER_LOT_ID, sectorId = OTHER_SECTOR_ID, total = 100, available = 99))
        reservationRepository.save(aReservation(lotId = OTHER_LOT_ID, quantity = 1, status = otherStatus))
        reservationRepository.save(aReservation(lotId = LOT_ID, quantity = 3))
    }

    private fun available(lotId: UUID) = assertNotNull(lotStockRepository.findByLotId(lotId)).available

    @Test
    fun `should give the tickets of every reservation back to its lot`() {
        saveTwoHeldLots()

        service.release(ReleaseReservationsCommand(ORDER_ID))

        assertEquals(100, available(LOT_ID))
        assertEquals(100, available(OTHER_LOT_ID))
        assertEquals(
            listOf(ReservationStatus.RELEASED, ReservationStatus.RELEASED),
            reservationRepository.findByOrderId(ORDER_ID).map { it.status },
        )
    }

    /** The reservations were saved OTHER_LOT_ID first; the locks must still go LOT_ID first. */
    @Test
    fun `should lock the lots in lotId order`() {
        saveTwoHeldLots()

        service.release(ReleaseReservationsCommand(ORDER_ID))

        assertEquals(listOf(LOT_ID, OTHER_LOT_ID), lotStockRepository.lockedLotIds)
    }

    @Test
    fun `should give the tickets back only once when released twice`() {
        saveTwoHeldLots()
        service.release(ReleaseReservationsCommand(ORDER_ID))

        service.release(ReleaseReservationsCommand(ORDER_ID))

        assertEquals(100, available(LOT_ID))
        assertEquals(100, available(OTHER_LOT_ID))
    }

    @Test
    fun `should not give back the tickets of an expired reservation`() {
        saveTwoHeldLots(otherStatus = ReservationStatus.EXPIRED)

        service.release(ReleaseReservationsCommand(ORDER_ID))

        assertEquals(100, available(LOT_ID))
        assertEquals(99, available(OTHER_LOT_ID))
        assertEquals(
            listOf(ReservationStatus.RELEASED, ReservationStatus.EXPIRED),
            reservationRepository.findByOrderId(ORDER_ID).map { it.status },
        )
    }

    @Test
    fun `should never give back sold tickets`() {
        saveTwoHeldLots(otherStatus = ReservationStatus.CONFIRMED)

        assertFailsWith<InvalidReservationTransitionException> {
            service.release(ReleaseReservationsCommand(ORDER_ID))
        }
    }

    @Test
    fun `should reject an order without reservations`() {
        assertFailsWith<IllegalStateException> {
            service.release(ReleaseReservationsCommand(ORDER_ID))
        }
    }

    @Test
    fun `should reject a reservation whose lot has no stock`() {
        reservationRepository.save(aReservation(lotId = LOT_ID))

        assertFailsWith<LotStockNotFoundException> {
            service.release(ReleaseReservationsCommand(ORDER_ID))
        }
    }
}
