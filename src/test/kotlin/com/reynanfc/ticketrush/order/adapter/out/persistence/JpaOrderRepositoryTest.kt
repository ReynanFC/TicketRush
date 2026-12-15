package com.reynanfc.ticketrush.order.adapter.out.persistence

import com.reynanfc.ticketrush.TestcontainersConfiguration
import com.reynanfc.ticketrush.order.adapter.out.persistence.repository.SpringDataOrderRepository
import com.reynanfc.ticketrush.order.domain.state.AwaitingPayment
import com.reynanfc.ticketrush.order.domain.state.Created
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import com.reynanfc.ticketrush.order.domain.state.Paid
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.EVENT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.IDEMPOTENCY_KEY
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.USER_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.aPlacedItem
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOrder
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOtherSectorItem
import org.junit.jupiter.api.AfterEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.context.annotation.Import
import com.reynanfc.ticketrush.order.domain.exception.ConcurrentOrderUpdateException
import com.reynanfc.ticketrush.order.domain.exception.DuplicateIdempotencyKeyException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Integration tests for [JpaOrderRepository] against a real Postgres (Testcontainers) with the migrations applied by Flyway.
 *
 * Same setup as `JpaEventRepositoryTest`: no test transaction, so every call hits the database. They prove that:
 * - a new order comes back with its items, prices and state;
 * - a later state (after `apply`) is saved and restored, not replayed from `Created`;
 * - a stale copy cannot overwrite a newer one (optimistic lock): the pay × cancel race;
 * - one order per (userId, idempotencyKey) (#39): the unique constraint of V6 becomes the core's
 *   DuplicateIdempotencyKeyException, and an order is found by its buyer and key.
 *
 * The text of each state in the status column is tested in `OrderPersistenceMapperTest`, without a database.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration::class, JpaOrderRepository::class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class JpaOrderRepositoryTest {

    @Autowired
    private lateinit var repository: JpaOrderRepository

    @Autowired
    private lateinit var springDataRepository: SpringDataOrderRepository

    /** No rollback without a test transaction, so clean up by hand. The items go with their order. */
    @AfterEach
    fun cleanUp() {
        springDataRepository.deleteAll()
    }

    @Test
    fun `should save and find a new order with its items`() {
        val order = anOrder(
            items = listOf(
                aPlacedItem(quantity = 2, unitPriceCents = 15_000),
                anOtherSectorItem(quantity = 1, unitPriceCents = 40_000),
            ),
        )

        repository.save(order)
        val found = assertNotNull(repository.findById(order.id))

        assertEquals(order.id, found.id)
        assertEquals(USER_ID, found.userId)
        assertEquals(EVENT_ID, found.eventId)
        assertEquals(Created, found.state)
        assertEquals(order.items.toSet(), found.items.toSet())
        assertEquals(70_000, found.totalCents)
    }

    @Test
    fun `should return null when the order does not exist`() {
        assertNull(repository.findById(UUID.randomUUID()))
    }

    /** The same flow as the use cases: load, change through the domain, save again. */
    @Test
    fun `should save the new state of an order that already exists`() {
        val order = anOrder()
        repository.save(order)

        val loaded = assertNotNull(repository.findById(order.id))
        loaded.apply(OrderEvent.StockReserved)
        repository.save(loaded)

        val found = assertNotNull(repository.findById(order.id))
        assertEquals(AwaitingPayment, found.state)
        assertEquals(1, springDataRepository.count())
    }

    @Test
    fun `should restore a paid order as paid`() {
        val order = anOrder().apply {
            apply(OrderEvent.StockReserved)
            apply(OrderEvent.PaymentConfirmed)
        }

        repository.save(order)
        val found = assertNotNull(repository.findById(order.id))

        assertEquals(Paid, found.state)
    }

    /**
     * The buyer pays and cancels at the same time: both requests load the order while it is AwaitingPayment.
     * The payment saves first; the cancel holds a stale copy and must not turn a paid order into a cancelled one.
     */
    @Test
    fun `should reject saving an order that changed since it was read`() {
        val order = anOrder().apply { apply(OrderEvent.StockReserved) }
        repository.save(order)
        val paying = assertNotNull(repository.findById(order.id))
        val cancelling = assertNotNull(repository.findById(order.id))

        paying.apply(OrderEvent.PaymentConfirmed)
        repository.save(paying)
        cancelling.apply(OrderEvent.CancelRequested)

        // Translated by the adapter (#37): the core only knows its own exception, with Spring's kept as the cause.
        val exception = assertFailsWith<ConcurrentOrderUpdateException> { repository.save(cancelling) }

        assertEquals(order.id, exception.orderId)
        assertIs<OptimisticLockingFailureException>(exception.cause)

        assertEquals(Paid, assertNotNull(repository.findById(order.id)).state)
    }

    /** No false conflicts: load, change and save again, step by step. */
    @Test
    fun `should accept consecutive updates that each start from a fresh read`() {
        val order = anOrder()
        repository.save(order)

        listOf(OrderEvent.StockReserved, OrderEvent.PaymentConfirmed).forEach { event ->
            val loaded = assertNotNull(repository.findById(order.id))
            loaded.apply(event)
            repository.save(loaded)
        }

        assertEquals(Paid, assertNotNull(repository.findById(order.id)).state)
    }

    @Test
    fun `should find an order by its buyer and Idempotency-Key`() {
        val order = anOrder(idempotencyKey = IDEMPOTENCY_KEY)
        repository.save(order)

        val found = assertNotNull(repository.findByUserIdAndIdempotencyKey(USER_ID, IDEMPOTENCY_KEY))

        assertEquals(order.id, found.id)
        assertEquals(IDEMPOTENCY_KEY, found.idempotencyKey)
        assertEquals(order.items.toSet(), found.items.toSet())
    }

    /** The key belongs to the buyer: another buyer's lookup with the same key finds nothing. */
    @Test
    fun `should not find the order of another buyer with the same key`() {
        repository.save(anOrder(idempotencyKey = IDEMPOTENCY_KEY))

        assertNull(repository.findByUserIdAndIdempotencyKey(UUID.randomUUID(), IDEMPOTENCY_KEY))
    }

    /** The twin request that lost the race: its INSERT breaks the unique constraint of V6. */
    @Test
    fun `should reject a second order of the same buyer with the same key`() {
        repository.save(anOrder(idempotencyKey = IDEMPOTENCY_KEY))
        val twin = anOrder(idempotencyKey = IDEMPOTENCY_KEY)

        // Translated by the adapter: the core only knows its own exception, with Spring's kept as the cause.
        val exception = assertFailsWith<DuplicateIdempotencyKeyException> { repository.save(twin) }

        assertEquals(USER_ID, exception.userId)
        assertEquals(IDEMPOTENCY_KEY, exception.idempotencyKey)
        assertIs<DataIntegrityViolationException>(exception.cause)
        assertEquals(1, springDataRepository.count())
    }

    @Test
    fun `should accept the same key for another buyer`() {
        repository.save(anOrder(userId = USER_ID, idempotencyKey = IDEMPOTENCY_KEY))
        repository.save(anOrder(userId = UUID.randomUUID(), idempotencyKey = IDEMPOTENCY_KEY))

        assertEquals(2, springDataRepository.count())
    }
}
