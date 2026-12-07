package com.reynanfc.ticketrush.inventory.application.service

import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ConfirmReservationsCommand
import com.reynanfc.ticketrush.inventory.domain.enums.ReservationStatus
import com.reynanfc.ticketrush.inventory.domain.exception.InvalidReservationTransitionException
import com.reynanfc.ticketrush.inventory.fakes.InMemoryReservationRepository
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.ORDER_ID
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.aReservation
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Unit tests for [ConfirmReservationsService], with the in-memory repository:
 * - every reservation of the order becomes CONFIRMED, and other orders are left alone;
 * - confirming twice is a no-op (a duplicate message);
 * - an EXPIRED reservation cannot be sold, and then nothing of the order is confirmed;
 * - an order without reservations is an error.
 *
 * The lock behind findByOrderIdForUpdate is tested in `JpaInventoryRepositoryTest`.
 */
class ConfirmReservationsServiceTest {

    private val reservationRepository = InMemoryReservationRepository()
    private val service = ConfirmReservationsService(reservationRepository)

    @Test
    fun `should confirm every reservation of the order`() {
        reservationRepository.save(aReservation(lotId = LOT_ID))
        reservationRepository.save(aReservation(lotId = OTHER_LOT_ID))

        service.confirm(ConfirmReservationsCommand(ORDER_ID))

        assertEquals(
            listOf(ReservationStatus.CONFIRMED, ReservationStatus.CONFIRMED),
            reservationRepository.findByOrderId(ORDER_ID).map { it.status },
        )
    }

    @Test
    fun `should leave the reservations of other orders alone`() {
        val otherOrderId = UUID.randomUUID()
        reservationRepository.save(aReservation())
        reservationRepository.save(aReservation(orderId = otherOrderId))

        service.confirm(ConfirmReservationsCommand(ORDER_ID))

        assertEquals(ReservationStatus.PENDING, reservationRepository.findByOrderId(otherOrderId).single().status)
    }

    @Test
    fun `should accept a second confirmation of the same order`() {
        reservationRepository.save(aReservation())
        service.confirm(ConfirmReservationsCommand(ORDER_ID))

        service.confirm(ConfirmReservationsCommand(ORDER_ID))

        assertEquals(ReservationStatus.CONFIRMED, reservationRepository.findByOrderId(ORDER_ID).single().status)
    }

    /** All or nothing: the PENDING one must not be saved as CONFIRMED when its sibling cannot be sold. */
    @Test
    fun `should confirm nothing when one reservation already expired`() {
        reservationRepository.save(aReservation(lotId = LOT_ID))
        reservationRepository.save(aReservation(lotId = OTHER_LOT_ID, status = ReservationStatus.EXPIRED))

        assertFailsWith<InvalidReservationTransitionException> {
            service.confirm(ConfirmReservationsCommand(ORDER_ID))
        }

        assertEquals(
            listOf(ReservationStatus.PENDING, ReservationStatus.EXPIRED),
            reservationRepository.findByOrderId(ORDER_ID).map { it.status },
        )
    }

    @Test
    fun `should reject an order without reservations`() {
        assertFailsWith<IllegalStateException> {
            service.confirm(ConfirmReservationsCommand(ORDER_ID))
        }
    }
}
