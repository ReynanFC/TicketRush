package com.reynanfc.ticketrush.order

import com.reynanfc.ticketrush.TestcontainersConfiguration
import com.reynanfc.ticketrush.catalog.adapter.out.persistence.repository.SpringDataEventRepository
import com.reynanfc.ticketrush.catalog.application.port.`in`.command.PublishEventCommand
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.AddLotUseCase
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.AddSectorUseCase
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.CreateEventUseCase
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.PublishEventUseCase
import com.reynanfc.ticketrush.catalog.fixtures.AddLotCommandFixtures.anAddLotCommand
import com.reynanfc.ticketrush.catalog.fixtures.AddSectorCommandFixtures.anAddSectorCommand
import com.reynanfc.ticketrush.catalog.fixtures.CreateEventCommandFixtures.aCreateEventCommand
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.entity.ReservationEntity
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository.SpringDataLotStockRepository
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository.SpringDataReservationRepository
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ExpireDueReservationsUseCase
import com.reynanfc.ticketrush.inventory.application.port.out.LotStockRepository
import com.reynanfc.ticketrush.inventory.domain.enums.ReservationStatus
import com.reynanfc.ticketrush.order.adapter.out.persistence.repository.SpringDataOrderRepository
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CancelOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CreateOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.PayOrderUseCase
import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.domain.exception.ConcurrentOrderUpdateException
import com.reynanfc.ticketrush.order.domain.exception.OrderTransitionNotAllowedException
import com.reynanfc.ticketrush.order.domain.exception.PaymentTooLateException
import com.reynanfc.ticketrush.order.domain.model.Order
import com.reynanfc.ticketrush.order.domain.state.AwaitingPayment
import com.reynanfc.ticketrush.order.domain.state.Cancelled
import com.reynanfc.ticketrush.order.domain.state.Expired
import com.reynanfc.ticketrush.order.domain.state.Paid
import com.reynanfc.ticketrush.order.fixtures.CreateOrderFixtures.aCreateOrderCommand
import com.reynanfc.ticketrush.order.fixtures.CreateOrderFixtures.anItem
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.RepeatedTest
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The races of ADR 0006 and #37, with the real beans, real transactions and a real Postgres. No test transaction:
 * each thread opens its own, like real requests and the real scheduler do. They prove that:
 * - **pay × cancel**: exactly one wins; the order's version decides, so the loser never touches the reservations
 *   and never sees an inventory exception;
 * - **pay × expire**: exactly one wins; the reservation decides. Never Paid with an EXPIRED reservation, never tickets
 *   given back for a CONFIRMED one;
 * - **sweep × cancel** of the same order, and **sweeps × new orders** on the same lots: no deadlock, and every ticket is
 *   counted exactly once (available = total - PENDING - CONFIRMED);
 * - **same Idempotency-Key at the same time** (#39): one order, its tickets held once, and every request answered with
 *   it. The unique constraint is the arbiter; the losers roll back their reservations.
 *
 * A race does not happen the same way every run, so the two-request races are repeated. A broken implementation may
 * pass a run by luck; a correct one never fails.
 *
 * The scheduler is off: the sweep runs only when a test calls it.
 */
@SpringBootTest(properties = ["ticketrush.inventory.expiration.enabled=false"])
@Import(TestcontainersConfiguration::class)
class OrderConcurrencyTest {

    @Autowired private lateinit var createOrder: CreateOrderUseCase
    @Autowired private lateinit var payOrder: PayOrderUseCase
    @Autowired private lateinit var cancelOrder: CancelOrderUseCase
    @Autowired private lateinit var expireDueReservations: ExpireDueReservationsUseCase
    @Autowired private lateinit var orderRepository: OrderRepository
    @Autowired private lateinit var lotStockRepository: LotStockRepository

    @Autowired private lateinit var createEvent: CreateEventUseCase
    @Autowired private lateinit var addSector: AddSectorUseCase
    @Autowired private lateinit var addLot: AddLotUseCase
    @Autowired private lateinit var publishEvent: PublishEventUseCase

    @Autowired private lateinit var springDataOrderRepository: SpringDataOrderRepository
    @Autowired private lateinit var springDataReservationRepository: SpringDataReservationRepository
    @Autowired private lateinit var springDataLotStockRepository: SpringDataLotStockRepository
    @Autowired private lateinit var springDataEventRepository: SpringDataEventRepository

    @AfterEach
    fun cleanUp() {
        springDataOrderRepository.deleteAll()
        springDataReservationRepository.deleteAll()
        springDataLotStockRepository.deleteAll()
        springDataEventRepository.deleteAll()
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Setup
    // ---------------------------------------------------------------------------------------------------------------

    private data class Lots(val first: UUID, val second: UUID)

    /** A published event with two sectors, one lot of [quantity] tickets each, on sale now. */
    private fun twoLotsOnSale(quantity: Int): Lots {
        val now = Instant.now()
        val event = createEvent.create(aCreateEventCommand(startsAt = now.plus(Duration.ofDays(30))))
        val lotIds = listOf("Pista", "Camarote").map { name ->
            val sector = addSector.addSector(anAddSectorCommand(eventId = event.id, name = name))
            addLot.addLot(
                anAddLotCommand(
                    eventId = event.id,
                    sectorId = sector.id,
                    quantity = quantity,
                    startsAt = now.minus(Duration.ofDays(1)),
                    endsAt = now.plus(Duration.ofDays(10)),
                ),
            ).id
        }
        publishEvent.publish(PublishEventCommand(event.id))
        return Lots(lotIds[0], lotIds[1])
    }

    private fun anOrderAwaitingPayment(vararg items: Pair<UUID, Int>): Order {
        val order = createOrder.create(
            aCreateOrderCommand(items = items.map { (lotId, quantity) -> anItem(lotId = lotId, quantity = quantity) }),
        )
        assertEquals(AwaitingPayment, order.state, "setup: the order must hold its tickets")
        return order
    }

    /** Pretends the 10 minutes are over for [orderId]. */
    private fun makeDue(orderId: UUID) {
        springDataReservationRepository.findAll()
            .filter { it.orderId == orderId }
            .forEach { springDataReservationRepository.save(it.apply { expiresAt = Instant.now().minusSeconds(1) }) }
    }

    private fun reservationsOf(orderId: UUID): List<ReservationEntity> =
        springDataReservationRepository.findAll().filter { it.orderId == orderId }

    private fun orderState(orderId: UUID) = assertNotNull(orderRepository.findById(orderId)).state

    private fun available(lotId: UUID) = assertNotNull(lotStockRepository.findByLotId(lotId)).available

    /** Every ticket counted once: what is not available is held (PENDING) or sold (CONFIRMED), nothing else. */
    private fun assertStockMatchesReservations(lotId: UUID, total: Int) {
        val heldOrSold = springDataReservationRepository.findAll()
            .filter { it.lotId == lotId && it.status in setOf(ReservationStatus.PENDING, ReservationStatus.CONFIRMED) }
            .sumOf { it.quantity }
        assertEquals(total - heldOrSold, available(lotId), "available tickets of lot $lotId")
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Race helper
    // ---------------------------------------------------------------------------------------------------------------

    /**
     * One concurrent call: what it runs, and which exceptions mean "lost the race" (expected).
     * Anything else (a deadlock, a lock timeout, an inventory exception leaking) fails the test with the real error.
     */
    private class Racer(
        val name: String,
        val expectedFailures: Set<KClass<out Throwable>> = emptySet(),
        val action: () -> Unit,
    )

    /** What each racer ended with: null for success, or the exception it threw. */
    private fun race(vararg racers: Racer): Map<String, Throwable?> {
        val executor = Executors.newFixedThreadPool(racers.size)
        val start = CountDownLatch(1)
        try {
            val futures = racers.associate { racer ->
                racer.name to executor.submit<Throwable?> {
                    start.await()
                    runCatching { racer.action() }.exceptionOrNull()
                }
            }
            start.countDown()

            val results = futures.mapValues { (_, future) -> future.get(30, TimeUnit.SECONDS) }

            racers.forEach { racer ->
                val error = results.getValue(racer.name)
                if (error != null && racer.expectedFailures.none { it.isInstance(error) }) {
                    fail("${racer.name} failed with an unexpected ${error::class.simpleName}: ${error.message}", error)
                }
            }
            return results
        } finally {
            executor.shutdownNow()
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // pay × cancel: the order's version is the arbiter
    // ---------------------------------------------------------------------------------------------------------------

    @RepeatedTest(10)
    fun `pay and cancel at the same time - exactly one wins and the reservations follow it`() {
        val lots = twoLotsOnSale(quantity = 100)
        val order = anOrderAwaitingPayment(lots.first to 3)

        // A loser that read the order before the winner saved gets a conflict; one that read it after gets the
        // state machine's refusal. Never an inventory exception: it must not even reach the reservations.
        val loserFailures = setOf(ConcurrentOrderUpdateException::class, OrderTransitionNotAllowedException::class)
        val results = race(
            Racer("pay", loserFailures) { payOrder.pay(order.id) },
            Racer("cancel", loserFailures) { cancelOrder.cancel(order.id) },
        )

        assertEquals(1, results.values.count { it == null }, "exactly one must win: $results")
        val reservation = reservationsOf(order.id).single()
        when (orderState(order.id)) {
            Paid -> {
                assertEquals(ReservationStatus.CONFIRMED, reservation.status)
                assertEquals(97, available(lots.first))
            }
            Cancelled -> {
                assertEquals(ReservationStatus.RELEASED, reservation.status)
                assertEquals(100, available(lots.first))
            }
            else -> fail("unexpected final state ${orderState(order.id)}")
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // pay × expire: the reservation is the arbiter (ADR 0006)
    // ---------------------------------------------------------------------------------------------------------------

    @RepeatedTest(10)
    fun `pay and expire at the same time - never paid with an expired reservation`() {
        val lots = twoLotsOnSale(quantity = 100)
        val order = anOrderAwaitingPayment(lots.first to 3)
        makeDue(order.id)

        // The payment loses either at the reservation (already EXPIRED) or at the order's version (the expiration's
        // listener saved Expired first). The sweep itself never loses: it skips what it cannot lock.
        val results = race(
            Racer("pay", setOf(PaymentTooLateException::class, ConcurrentOrderUpdateException::class)) {
                payOrder.pay(order.id)
            },
            Racer("sweep") { expireDueReservations.expireDue() },
        )

        val reservation = reservationsOf(order.id).single()
        if (results.getValue("pay") == null) {
            assertEquals(Paid, orderState(order.id))
            assertEquals(ReservationStatus.CONFIRMED, reservation.status)
            assertEquals(97, available(lots.first))
        } else {
            assertEquals(Expired, orderState(order.id))
            assertEquals(ReservationStatus.EXPIRED, reservation.status)
            assertEquals(100, available(lots.first))
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Same Idempotency-Key at the same time: the unique constraint is the arbiter (#39)
    // ---------------------------------------------------------------------------------------------------------------

    /**
     * A double click, or a client that retries before the first answer: every request misses the lookup by key, so
     * all of them reserve. Only one INSERT passes the unique constraint; the others roll back together with their
     * reservations and answer with the winner's order. No request may fail.
     */
    @RepeatedTest(10)
    fun `same Idempotency-Key at the same time - one order and the tickets held once`() {
        val lots = twoLotsOnSale(quantity = 100)
        val command = aCreateOrderCommand(items = listOf(anItem(lotId = lots.first, quantity = 2)), idempotencyKey = UUID.randomUUID())

        val orderIds = java.util.concurrent.ConcurrentHashMap.newKeySet<UUID>()
        race(*Array(5) { index -> Racer("request-$index") { orderIds += createOrder.create(command).id } })

        val orderId = orderIds.single()
        assertEquals(1, springDataOrderRepository.count())
        assertEquals(AwaitingPayment, orderState(orderId))
        assertEquals(1, reservationsOf(orderId).size)
        assertEquals(1, springDataReservationRepository.count(), "the losers' reservations must be rolled back")
        assertEquals(98, available(lots.first))
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Deadlocks: everyone locks reservations first, then lots in lotId order (ADR 0005)
    // ---------------------------------------------------------------------------------------------------------------

    /**
     * The sweep and the buyer's cancel go after the same reservations, in two lots. The sweep never waits for a
     * reservation (SKIP LOCKED), so it may take one and skip the other: each ticket must still come back exactly once.
     * The order ends Cancelled or Expired, whichever saved first; the other one is told so, not left half done.
     */
    @RepeatedTest(10)
    fun `sweep and cancel on the same order - no deadlock and every ticket back once`() {
        val lots = twoLotsOnSale(quantity = 100)
        val order = anOrderAwaitingPayment(lots.first to 2, lots.second to 1)
        makeDue(order.id)

        race(
            Racer("cancel", setOf(ConcurrentOrderUpdateException::class, OrderTransitionNotAllowedException::class)) {
                cancelOrder.cancel(order.id)
            },
            Racer("sweep") { expireDueReservations.expireDue() },
        )

        assertTrue(orderState(order.id) in setOf(Cancelled, Expired), "final state ${orderState(order.id)}")
        assertTrue(
            reservationsOf(order.id).all { it.status in setOf(ReservationStatus.RELEASED, ReservationStatus.EXPIRED) },
            "reservations ${reservationsOf(order.id).map { it.status }}",
        )
        assertEquals(100, available(lots.first))
        assertEquals(100, available(lots.second))
    }

    /**
     * Several sweeps (several instances of the application) expire old orders while new buyers reserve the same two
     * lots, listing them in both orders. Locking the lots in any other order than lotId would deadlock here.
     */
    @Test
    fun `sweeps and new orders on the same lots - no deadlock and every ticket counted once`() {
        val total = 1000
        val lots = twoLotsOnSale(quantity = total)
        val oldOrders = List(30) { anOrderAwaitingPayment(lots.first to 1, lots.second to 1) }
        oldOrders.forEach { makeDue(it.id) }

        val expiredBySweeps = java.util.concurrent.atomic.AtomicInteger()
        val sweeps = List(3) { index ->
            Racer("sweep-$index") { expiredBySweeps.addAndGet(expireDueReservations.expireDue()) }
        }
        val buyers = List(30) { index ->
            val items = if (index % 2 == 0) listOf(lots.first to 1, lots.second to 1) else listOf(lots.second to 1, lots.first to 1)
            Racer("buyer-$index") { anOrderAwaitingPayment(*items.toTypedArray()) }
        }

        race(*(sweeps + buyers).toTypedArray())

        assertEquals(60, expiredBySweeps.get(), "the 30 old orders hold 60 reservations; each expires exactly once")
        oldOrders.forEach { assertEquals(Expired, orderState(it.id)) }
        assertStockMatchesReservations(lots.first, total)
        assertStockMatchesReservations(lots.second, total)
        assertEquals(total - 30, available(lots.first))
        assertEquals(total - 30, available(lots.second))
    }
}
