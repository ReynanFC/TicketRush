package com.reynanfc.ticketrush.inventory.application.service

import com.reynanfc.ticketrush.inventory.domain.enums.ReservationStatus
import com.reynanfc.ticketrush.inventory.fakes.InMemoryLotStockRepository
import com.reynanfc.ticketrush.inventory.fakes.InMemoryReservationRepository
import com.reynanfc.ticketrush.inventory.fakes.RecordingReservationsExpiredNotifier
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_SECTOR_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.aLotStock
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.ORDER_ID
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.aReservation
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Unit tests for [ExpireDueReservationsService], with the in-memory repositories, a recording notifier and a fixed
 * clock (no waiting 10 minutes):
 * - a PENDING reservation whose time ran out becomes EXPIRED and its tickets go back to its lot;
 * - a reservation not yet due is left alone;
 * - each order is notified once, even with reservations in two lots, and only for what really expired;
 * - the lots are locked in lotId order (ADR 0005);
 * - one sweep handles at most one batch.
 *
 * SKIP LOCKED needs a real database: see `JpaInventoryRepositoryTest`.
 */
class ExpireDueReservationsServiceTest {

    private val now: Instant = Instant.parse("2026-12-08T18:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)

    private val reservationRepository = InMemoryReservationRepository()
    private val lotStockRepository = InMemoryLotStockRepository()
    private val notifier = RecordingReservationsExpiredNotifier()

    private fun service(batchSize: Int = 100) =
        ExpireDueReservationsService(reservationRepository, lotStockRepository, notifier, clock, batchSize)

    private val due = now.minus(Duration.ofSeconds(1))
    private val notYetDue = now.plus(Duration.ofMinutes(5))

    private fun available(lotId: UUID) = assertNotNull(lotStockRepository.findByLotId(lotId)).available

    private fun statusOf(orderId: UUID, lotId: UUID) =
        reservationRepository.findAll().single { it.orderId == orderId && it.lotId == lotId }.status

    @Test
    fun `should expire a due reservation and give its tickets back`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100, available = 97))
        reservationRepository.save(aReservation(lotId = LOT_ID, quantity = 3, expiresAt = due))

        val expired = service().expireDue()

        assertEquals(1, expired)
        assertEquals(100, available(LOT_ID))
        assertEquals(ReservationStatus.EXPIRED, statusOf(ORDER_ID, LOT_ID))
    }

    @Test
    fun `should expire a reservation that is due exactly now`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100, available = 97))
        reservationRepository.save(aReservation(lotId = LOT_ID, quantity = 3, expiresAt = now))

        assertEquals(1, service().expireDue())
    }

    @Test
    fun `should leave a reservation that is not due yet`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100, available = 97))
        reservationRepository.save(aReservation(lotId = LOT_ID, quantity = 3, expiresAt = notYetDue))

        val expired = service().expireDue()

        assertEquals(0, expired)
        assertEquals(97, available(LOT_ID))
        assertEquals(ReservationStatus.PENDING, statusOf(ORDER_ID, LOT_ID))
        assertTrue(notifier.notified.isEmpty())
    }

    @Test
    fun `should notify an order once even when it held two lots`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100, available = 97))
        lotStockRepository.save(aLotStock(lotId = OTHER_LOT_ID, sectorId = OTHER_SECTOR_ID, total = 100, available = 99))
        reservationRepository.save(aReservation(lotId = LOT_ID, quantity = 3, expiresAt = due))
        reservationRepository.save(aReservation(lotId = OTHER_LOT_ID, quantity = 1, expiresAt = due))

        val expired = service().expireDue()

        assertEquals(2, expired)
        assertEquals(listOf(ORDER_ID), notifier.notified)
        assertEquals(100, available(LOT_ID))
        assertEquals(100, available(OTHER_LOT_ID))
    }

    @Test
    fun `should notify every order that expired`() {
        val otherOrderId = UUID.randomUUID()
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100, available = 95))
        reservationRepository.save(aReservation(orderId = ORDER_ID, lotId = LOT_ID, quantity = 3, expiresAt = due))
        reservationRepository.save(aReservation(orderId = otherOrderId, lotId = LOT_ID, quantity = 2, expiresAt = due))

        service().expireDue()

        assertEquals(setOf(ORDER_ID, otherOrderId), notifier.notified.toSet())
        assertEquals(2, notifier.notified.size)
        assertEquals(100, available(LOT_ID))
    }

    @Test
    fun `should not notify anything when nothing is due`() {
        val expired = service().expireDue()

        assertEquals(0, expired)
        assertTrue(notifier.notified.isEmpty())
    }

    /** Two reservations in the same lot: one lock on that lot, not two, and always in lotId order. */
    @Test
    fun `should lock each lot once in lot order`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100, available = 95))
        lotStockRepository.save(aLotStock(lotId = OTHER_LOT_ID, sectorId = OTHER_SECTOR_ID, total = 100, available = 99))
        reservationRepository.save(aReservation(orderId = UUID.randomUUID(), lotId = OTHER_LOT_ID, quantity = 1, expiresAt = due))
        reservationRepository.save(aReservation(orderId = UUID.randomUUID(), lotId = LOT_ID, quantity = 3, expiresAt = due))
        reservationRepository.save(aReservation(orderId = UUID.randomUUID(), lotId = LOT_ID, quantity = 2, expiresAt = due))

        service().expireDue()

        assertEquals(listOf(LOT_ID, OTHER_LOT_ID), lotStockRepository.lockedLotIds)
        assertEquals(100, available(LOT_ID))
    }

    @Test
    fun `should handle at most one batch per sweep`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100, available = 97))
        repeat(3) {
            reservationRepository.save(aReservation(orderId = UUID.randomUUID(), lotId = LOT_ID, quantity = 1, expiresAt = due))
        }

        val expired = service(batchSize = 2).expireDue()

        assertEquals(2, expired)
        assertEquals(99, available(LOT_ID))
        assertEquals(1, reservationRepository.findAll().count { it.status == ReservationStatus.PENDING })
    }
}
