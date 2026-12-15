package com.reynanfc.ticketrush.inventory.adapter.out.persistence

import com.reynanfc.ticketrush.TestcontainersConfiguration
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository.SpringDataLotStockRepository
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository.SpringDataReservationRepository
import com.reynanfc.ticketrush.inventory.domain.enums.ReservationStatus
import com.reynanfc.ticketrush.inventory.domain.model.Reservation
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_SECTOR_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.SECTOR_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.aLotStock
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.EXPIRES_AT
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.ORDER_ID
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.aReservation
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Nested
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.context.annotation.Import
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.transaction.IllegalTransactionStateException
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Integration test against a real Postgres (Testcontainers) with the V2 schema applied by Flyway.
// Same setup as JpaEventRepositoryTest: no test transaction, so every call hits the database.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration::class, JpaLotStockRepository::class, JpaReservationRepository::class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class JpaInventoryRepositoryTest {

    @Autowired
    private lateinit var lotStockRepository: JpaLotStockRepository

    @Autowired
    private lateinit var reservationRepository: JpaReservationRepository

    @Autowired
    private lateinit var springDataLotStockRepository: SpringDataLotStockRepository

    @Autowired
    private lateinit var springDataReservationRepository: SpringDataReservationRepository

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    // No rollback without a test transaction, so clean up by hand. Reservations first, because of the FK.
    @AfterEach
    fun cleanUp() {
        springDataReservationRepository.deleteAll()
        springDataLotStockRepository.deleteAll()
    }

    @Nested
    inner class LotStocks {

        @Test
        fun `should save and find a stock`() {
            lotStockRepository.save(aLotStock(total = 100, available = 40))

            val found = assertNotNull(lotStockRepository.findByLotId(LOT_ID))

            assertEquals(LOT_ID, found.lotId)
            assertEquals(SECTOR_ID, found.sectorId)
            assertEquals(100, found.total)
            assertEquals(40, found.available)
        }

        @Test
        fun `should update the available tickets`() {
            val stock = aLotStock(total = 100).also { lotStockRepository.save(it) }

            stock.reserve(ORDER_ID, quantity = 3, expiresAt = EXPIRES_AT)
            lotStockRepository.save(stock)

            assertEquals(97, assertNotNull(lotStockRepository.findByLotId(LOT_ID)).available)
        }

        @Test
        fun `should return null when the lot has no stock`() {
            assertNull(lotStockRepository.findByLotId(UUID.randomUUID()))
        }
    }

    @Nested
    inner class Reservations {

        @Test
        fun `should save and find a reservation`() {
            lotStockRepository.save(aLotStock())
            val reservation = aReservation(quantity = 3)

            reservationRepository.save(reservation)
            val found = assertNotNull(reservationRepository.findById(reservation.id))

            assertEquals(ORDER_ID, found.orderId)
            assertEquals(LOT_ID, found.lotId)
            assertEquals(3, found.quantity)
            assertEquals(EXPIRES_AT, found.expiresAt)
            assertEquals(ReservationStatus.PENDING, found.status)
        }

        @Test
        fun `should update the status`() {
            lotStockRepository.save(aLotStock())
            val reservation = aReservation().also { reservationRepository.save(it) }

            reservation.confirm()
            reservationRepository.save(reservation)

            assertEquals(ReservationStatus.CONFIRMED, assertNotNull(reservationRepository.findById(reservation.id)).status)
        }

        @Test
        fun `should reject a reservation for a lot without stock`() {
            assertFailsWith<DataIntegrityViolationException> {
                reservationRepository.save(aReservation(lotId = UUID.randomUUID()))
            }
        }

        @Test
        fun `should reject a second reservation for the same order and lot`() {
            lotStockRepository.save(aLotStock())
            reservationRepository.save(aReservation(orderId = ORDER_ID, lotId = LOT_ID))

            assertFailsWith<DataIntegrityViolationException> {
                reservationRepository.save(aReservation(orderId = ORDER_ID, lotId = LOT_ID))
            }
        }

        @Test
        fun `should accept reservations of the same order in different lots`() {
            lotStockRepository.save(aLotStock(lotId = LOT_ID))
            lotStockRepository.save(aLotStock(lotId = OTHER_LOT_ID, sectorId = OTHER_SECTOR_ID))

            reservationRepository.save(aReservation(orderId = ORDER_ID, lotId = LOT_ID))
            reservationRepository.save(aReservation(orderId = ORDER_ID, lotId = OTHER_LOT_ID))

            assertEquals(2, springDataReservationRepository.count())
        }

        /** Saved OTHER_LOT_ID first: the query must still return (and lock) LOT_ID first. */
        @Test
        fun `should find the reservations of an order sorted by lot`() {
            lotStockRepository.save(aLotStock(lotId = LOT_ID))
            lotStockRepository.save(aLotStock(lotId = OTHER_LOT_ID, sectorId = OTHER_SECTOR_ID))
            reservationRepository.save(aReservation(orderId = ORDER_ID, lotId = OTHER_LOT_ID))
            reservationRepository.save(aReservation(orderId = ORDER_ID, lotId = LOT_ID))
            reservationRepository.save(aReservation(orderId = UUID.randomUUID(), lotId = LOT_ID))

            val found = TransactionTemplate(transactionManager).execute {
                reservationRepository.findByOrderIdForUpdate(ORDER_ID)
            }!!

            assertEquals(listOf(LOT_ID, OTHER_LOT_ID), found.map { it.lotId })
        }

        /** Propagation MANDATORY: a lock outside a transaction would be released right away, so it is refused. */
        @Test
        fun `should refuse to lock the reservations outside a transaction`() {
            assertFailsWith<IllegalTransactionStateException> {
                reservationRepository.findByOrderIdForUpdate(ORDER_ID)
            }
        }
    }

    /** The expiration sweep's query (#36). EXPIRES_AT is the reference time: due means at or before it. */
    @Nested
    inner class DueReservations {

        private val now: Instant = EXPIRES_AT
        private val due: Instant = EXPIRES_AT.minus(Duration.ofSeconds(1))
        private val notYetDue: Instant = EXPIRES_AT.plus(Duration.ofMinutes(1))

        private fun findDue(limit: Int = 100): List<Reservation> =
            TransactionTemplate(transactionManager).execute { reservationRepository.findDueForUpdate(now, limit) }!!

        @Test
        fun `should find only pending reservations that are due`() {
            lotStockRepository.save(aLotStock())
            val dueReservation = aReservation(orderId = UUID.randomUUID(), expiresAt = due)
            reservationRepository.save(dueReservation)
            reservationRepository.save(aReservation(orderId = UUID.randomUUID(), expiresAt = now))
            reservationRepository.save(aReservation(orderId = UUID.randomUUID(), expiresAt = notYetDue))
            reservationRepository.save(
                aReservation(orderId = UUID.randomUUID(), expiresAt = due, status = ReservationStatus.CONFIRMED),
            )
            reservationRepository.save(
                aReservation(orderId = UUID.randomUUID(), expiresAt = due, status = ReservationStatus.RELEASED),
            )

            val found = findDue()

            assertEquals(2, found.size)
            assertTrue(found.all { it.status == ReservationStatus.PENDING && !it.expiresAt.isAfter(now) })
        }

        @Test
        fun `should return at most the limit`() {
            lotStockRepository.save(aLotStock())
            repeat(3) { reservationRepository.save(aReservation(orderId = UUID.randomUUID(), expiresAt = due)) }

            assertEquals(2, findDue(limit = 2).size)
        }

        /**
         * SKIP LOCKED: while another transaction holds an order's reservations (a payment in progress), the sweep
         * does not wait for it; it skips those rows and takes the rest. Without SKIP LOCKED this test would block
         * until the other transaction ends.
         */
        @Test
        fun `should skip reservations another transaction is holding`() {
            val busyOrderId = UUID.randomUUID()
            lotStockRepository.save(aLotStock())
            reservationRepository.save(aReservation(orderId = busyOrderId, expiresAt = due))
            reservationRepository.save(aReservation(orderId = UUID.randomUUID(), expiresAt = due))

            val locked = CountDownLatch(1)
            val release = CountDownLatch(1)
            val executor = Executors.newSingleThreadExecutor()
            try {
                val holder = executor.submit {
                    TransactionTemplate(transactionManager).executeWithoutResult {
                        reservationRepository.findByOrderIdForUpdate(busyOrderId)
                        locked.countDown()
                        release.await(10, TimeUnit.SECONDS)
                    }
                }
                assertTrue(locked.await(10, TimeUnit.SECONDS))

                val found = findDue()

                release.countDown()
                holder.get(10, TimeUnit.SECONDS)
                assertEquals(1, found.size)
                assertTrue(found.none { it.orderId == busyOrderId })
            } finally {
                release.countDown()
                executor.shutdownNow()
            }
        }

        @Test
        fun `should refuse to lock due reservations outside a transaction`() {
            assertFailsWith<IllegalTransactionStateException> {
                reservationRepository.findDueForUpdate(now, 100)
            }
        }
    }
}
