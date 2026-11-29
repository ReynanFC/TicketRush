package com.reynanfc.ticketrush.inventory

import com.reynanfc.ticketrush.TestcontainersConfiguration
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository.SpringDataLotStockRepository
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository.SpringDataReservationRepository
import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ReserveTicketsCommand
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ReserveTicketsUseCase
import com.reynanfc.ticketrush.inventory.application.port.out.LotStockRepository
import com.reynanfc.ticketrush.inventory.domain.exception.InsufficientStockException
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_SECTOR_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.aLotStock
import com.reynanfc.ticketrush.inventory.fixtures.ReserveTicketsCommandFixtures.aReserveTicketsCommand
import com.reynanfc.ticketrush.inventory.fixtures.ReserveTicketsCommandFixtures.anItem
import org.junit.jupiter.api.AfterEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// Many buyers hit the same lots at the same time: the real bean (transaction included) against a real Postgres.
// No test transaction here on purpose: each thread must open its own, like real requests do (#15).
@SpringBootTest
@Import(TestcontainersConfiguration::class)
class ReserveTicketsConcurrencyTest {

    @Autowired
    private lateinit var reserveTickets: ReserveTicketsUseCase

    @Autowired
    private lateinit var lotStockRepository: LotStockRepository

    @Autowired
    private lateinit var springDataLotStockRepository: SpringDataLotStockRepository

    @Autowired
    private lateinit var springDataReservationRepository: SpringDataReservationRepository

    @AfterEach
    fun cleanUp() {
        springDataReservationRepository.deleteAll()
        springDataLotStockRepository.deleteAll()
    }

    private class Outcome {
        val success = AtomicInteger(0)
        val failure = AtomicInteger(0)

        // Kept whole, so a failing test says what went wrong instead of only how many times.
        val unexpected = ConcurrentLinkedQueue<Throwable>()
    }

    // Releases every buyer at once and waits for all of them.
    private fun runAtTheSameTime(commands: List<ReserveTicketsCommand>): Outcome {
        val outcome = Outcome()
        val executor = Executors.newFixedThreadPool(10)
        val start = CountDownLatch(1)

        commands.forEach { command ->
            executor.submit {
                start.await()
                try {
                    reserveTickets.reserve(command)
                    outcome.success.incrementAndGet()
                } catch (e: InsufficientStockException) {
                    outcome.failure.incrementAndGet()
                } catch (e: Exception) {
                    outcome.unexpected += e
                }
            }
        }
        start.countDown()
        executor.shutdown()
        assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS), "buyers did not finish in time")

        return outcome
    }

    @Test
    fun `should never reserve more tickets than the stock`() {
        lotStockRepository.save(aLotStock(total = 10))

        val outcome = runAtTheSameTime(
            List(50) { aReserveTicketsCommand(orderId = UUID.randomUUID(), items = listOf(anItem(quantity = 1))) },
        )

        assertTrue(outcome.unexpected.isEmpty(), "unexpected errors: ${outcome.unexpected.map { it.toString() }}")
        assertEquals(10, outcome.success.get(), "successful reservations")
        assertEquals(40, outcome.failure.get(), "rejected reservations")
        assertEquals(0, assertNotNull(lotStockRepository.findByLotId(LOT_ID)).available)
        assertEquals(10, springDataReservationRepository.count())
    }

    @Test
    fun `should not deadlock when orders list the same lots in opposite order`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 1000))
        lotStockRepository.save(aLotStock(lotId = OTHER_LOT_ID, sectorId = OTHER_SECTOR_ID, total = 1000))

        // Half of the orders list LOT_ID first, the other half OTHER_LOT_ID first. Locking in item order
        // would let two transactions wait on each other; Postgres would then abort one with a deadlock error.
        // Note: a broken implementation may pass now and then by luck; a correct one never fails.
        val outcome = runAtTheSameTime(
            List(50) { index ->
                val items = listOf(anItem(lotId = LOT_ID, quantity = 1), anItem(lotId = OTHER_LOT_ID, quantity = 1))
                aReserveTicketsCommand(
                    orderId = UUID.randomUUID(),
                    items = if (index % 2 == 0) items else items.reversed(),
                )
            },
        )

        assertTrue(outcome.unexpected.isEmpty(), "unexpected errors: ${outcome.unexpected.map { it.toString() }}")
        assertEquals(50, outcome.success.get(), "successful orders")
        assertEquals(950, assertNotNull(lotStockRepository.findByLotId(LOT_ID)).available)
        assertEquals(950, assertNotNull(lotStockRepository.findByLotId(OTHER_LOT_ID)).available)
        assertEquals(100, springDataReservationRepository.count())
    }
}
