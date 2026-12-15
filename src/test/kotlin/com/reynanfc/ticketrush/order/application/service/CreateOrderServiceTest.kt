package com.reynanfc.ticketrush.order.application.service

import com.reynanfc.ticketrush.inventory.api.InventoryReservations
import com.reynanfc.ticketrush.order.domain.exception.IdempotencyKeyReusedException
import com.reynanfc.ticketrush.order.domain.exception.ItemsFromDifferentEventsException
import com.reynanfc.ticketrush.order.domain.exception.LotNotOnSaleException
import com.reynanfc.ticketrush.order.domain.exception.TooManyTicketsException
import com.reynanfc.ticketrush.order.domain.exception.UnknownLotsException
import com.reynanfc.ticketrush.order.domain.model.Order
import com.reynanfc.ticketrush.order.domain.model.PlacedItem
import com.reynanfc.ticketrush.order.domain.state.AwaitingPayment
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import com.reynanfc.ticketrush.order.domain.state.Paid
import com.reynanfc.ticketrush.order.domain.state.Rejected
import com.reynanfc.ticketrush.order.fakes.FakeInventoryReservations
import com.reynanfc.ticketrush.order.fakes.FakePurchasableLotQuery
import com.reynanfc.ticketrush.order.fakes.InMemoryOrderRepository
import com.reynanfc.ticketrush.order.fakes.RecordingTransactionRunner
import com.reynanfc.ticketrush.order.fixtures.CreateOrderFixtures.aCreateOrderCommand
import com.reynanfc.ticketrush.order.fixtures.CreateOrderFixtures.aPurchasableLot
import com.reynanfc.ticketrush.order.fixtures.CreateOrderFixtures.anItem
import com.reynanfc.ticketrush.order.fixtures.CreateOrderFixtures.anOtherPurchasableLot
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.EVENT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.IDEMPOTENCY_KEY
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.LOT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.OTHER_EVENT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.SECTOR_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.USER_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.aPlacedItem
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Unit tests for [CreateOrderService], with fakes for the catalog, the inventory, the repository and the
 * transactions:
 * - a lot on sale with stock: the order is saved AwaitingPayment, with the catalog's prices, and its tickets held;
 * - no stock: the order is saved REJECTED, in a second transaction, and nothing is held;
 * - a lot unknown or not on sale: an error, nothing saved or held. Why a lot is not on sale (unpublished event,
 *   outside its window) is the catalog's decision, tested in `PurchasableLotQueryServiceTest`;
 * - the rules of ADR 0005 (one event, at most 4 tickets) still apply before anything is held;
 * - idempotency (#39): the same Idempotency-Key with the same items returns the order it created, as it is now,
 *   without holding or saving anything again; with other items it is refused; a twin request that saved first
 *   (simulated by [InMemoryOrderRepository.letTwinWinNextSave]) makes this one answer with the twin's order.
 *
 * Real transactions, Postgres and the real catalog and inventory are tested in `CreateOrderIntegrationTest`.
 */
class CreateOrderServiceTest {

    private val catalog = FakePurchasableLotQuery()
    private val inventory = FakeInventoryReservations()
    private val orderRepository = InMemoryOrderRepository()
    private val transactionRunner = RecordingTransactionRunner()

    private val service = CreateOrderService(catalog, inventory, orderRepository, transactionRunner)

    @Test
    fun `should save the order awaiting payment with the prices from the catalog`() {
        catalog.add(aPurchasableLot(priceCents = 15_000), anOtherPurchasableLot(priceCents = 40_000))

        val order = service.create(
            aCreateOrderCommand(items = listOf(anItem(lotId = LOT_ID, quantity = 2), anItem(lotId = OTHER_LOT_ID, quantity = 1))),
        )

        val saved = assertNotNull(orderRepository.findById(order.id))
        assertEquals(AwaitingPayment, saved.state)
        assertEquals(USER_ID, saved.userId)
        assertEquals(EVENT_ID, saved.eventId)
        assertEquals(70_000, saved.totalCents)
        assertEquals(SECTOR_ID, saved.items.single { it.lotId == LOT_ID }.sectorId)
    }

    @Test
    fun `should hold the tickets of every item for the order`() {
        catalog.add(aPurchasableLot(), anOtherPurchasableLot())

        val order = service.create(
            aCreateOrderCommand(items = listOf(anItem(lotId = LOT_ID, quantity = 2), anItem(lotId = OTHER_LOT_ID, quantity = 1))),
        )

        assertEquals(
            setOf(InventoryReservations.Item(LOT_ID, 2), InventoryReservations.Item(OTHER_LOT_ID, 1)),
            assertNotNull(inventory.reserved[order.id]).toSet(),
        )
        assertEquals(1, transactionRunner.transactions)
    }

    @Test
    fun `should save the order as rejected when a lot has no stock`() {
        catalog.add(aPurchasableLot())
        inventory.setAvailable(LOT_ID, 1)

        val order = service.create(aCreateOrderCommand(items = listOf(anItem(quantity = 2))))

        assertEquals(Rejected, order.state)
        assertEquals(Rejected, assertNotNull(orderRepository.findById(order.id)).state)
        assertTrue(inventory.reserved.isEmpty())
    }

    /** The first transaction rolled back; the rejection is recorded in a second one (ADR 0006, #33). */
    @Test
    fun `should record the rejection in a second transaction`() {
        catalog.add(aPurchasableLot())
        inventory.setAvailable(LOT_ID, 0)

        service.create(aCreateOrderCommand())

        assertEquals(2, transactionRunner.transactions)
    }

    @Test
    fun `should reject a lot the catalog does not know`() {
        val unknownLotId = UUID.randomUUID()
        catalog.add(aPurchasableLot())

        val exception = assertFailsWith<UnknownLotsException> {
            service.create(aCreateOrderCommand(items = listOf(anItem(lotId = LOT_ID), anItem(lotId = unknownLotId))))
        }

        assertEquals(setOf(unknownLotId), exception.lotIds)
        assertNothingSavedOrHeld()
    }

    @Test
    fun `should reject a lot that is not on sale`() {
        catalog.add(aPurchasableLot(onSale = false))

        val exception = assertFailsWith<LotNotOnSaleException> { service.create(aCreateOrderCommand()) }

        assertEquals(LOT_ID, exception.lotId)
        assertNothingSavedOrHeld()
    }

    @Test
    fun `should reject lots from different events before holding anything`() {
        catalog.add(aPurchasableLot(), anOtherPurchasableLot().copy(eventId = OTHER_EVENT_ID))

        assertFailsWith<ItemsFromDifferentEventsException> {
            service.create(aCreateOrderCommand(items = listOf(anItem(lotId = LOT_ID), anItem(lotId = OTHER_LOT_ID))))
        }
        assertNothingSavedOrHeld()
    }

    @Test
    fun `should reject more than 4 tickets before holding anything`() {
        catalog.add(aPurchasableLot())

        assertFailsWith<TooManyTicketsException> {
            service.create(aCreateOrderCommand(items = listOf(anItem(quantity = 5))))
        }
        assertNothingSavedOrHeld()
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Idempotency-Key (#39)
    // ---------------------------------------------------------------------------------------------------------------

    @Test
    fun `should return the same order when the same key comes again with the same items`() {
        catalog.add(aPurchasableLot())
        val command = aCreateOrderCommand(idempotencyKey = IDEMPOTENCY_KEY)

        val first = service.create(command)
        val retry = service.create(command)

        assertEquals(first.id, retry.id)
        assertEquals(1, orderRepository.count())
        assertEquals(setOf(first.id), inventory.reserved.keys, "the tickets must be held once")
        assertEquals(1, transactionRunner.transactions, "the retry must not open a transaction")
    }

    /** A retry may serialize the items in another order: still the same purchase. */
    @Test
    fun `should treat the same items in another order as the same request`() {
        catalog.add(aPurchasableLot(), anOtherPurchasableLot())
        val first = service.create(
            aCreateOrderCommand(
                items = listOf(anItem(lotId = LOT_ID, quantity = 2), anItem(lotId = OTHER_LOT_ID, quantity = 1)),
                idempotencyKey = IDEMPOTENCY_KEY,
            ),
        )

        val retry = service.create(
            aCreateOrderCommand(
                items = listOf(anItem(lotId = OTHER_LOT_ID, quantity = 1), anItem(lotId = LOT_ID, quantity = 2)),
                idempotencyKey = IDEMPOTENCY_KEY,
            ),
        )

        assertEquals(first.id, retry.id)
        assertEquals(1, orderRepository.count())
    }

    /** The answer to a retry is the order as it is now, not a snapshot of the first response. */
    @Test
    fun `should return the order in its current state on a retry`() {
        catalog.add(aPurchasableLot())
        val command = aCreateOrderCommand(idempotencyKey = IDEMPOTENCY_KEY)
        val first = service.create(command)
        val paid = assertNotNull(orderRepository.findById(first.id)).apply { apply(OrderEvent.PaymentConfirmed) }
        orderRepository.save(paid)

        val retry = service.create(command)

        assertEquals(first.id, retry.id)
        assertEquals(Paid, retry.state)
    }

    /**
     * A REJECTED order is still the answer to its key: the retry must not turn into a second try that holds the
     * tickets now available. To try again, the buyer starts a new purchase, with a new key.
     */
    @Test
    fun `should not try to reserve again when the order of the key was rejected`() {
        catalog.add(aPurchasableLot())
        inventory.setAvailable(LOT_ID, 0)
        val command = aCreateOrderCommand(idempotencyKey = IDEMPOTENCY_KEY)
        val first = service.create(command)
        inventory.setAvailable(LOT_ID, 100)

        val retry = service.create(command)

        assertEquals(first.id, retry.id)
        assertEquals(Rejected, retry.state)
        assertTrue(inventory.reserved.isEmpty())
    }

    @Test
    fun `should refuse the same key with other items`() {
        catalog.add(aPurchasableLot())
        val first = service.create(aCreateOrderCommand(items = listOf(anItem(quantity = 2)), idempotencyKey = IDEMPOTENCY_KEY))

        val exception = assertFailsWith<IdempotencyKeyReusedException> {
            service.create(aCreateOrderCommand(items = listOf(anItem(quantity = 3)), idempotencyKey = IDEMPOTENCY_KEY))
        }

        assertEquals(IDEMPOTENCY_KEY, exception.idempotencyKey)
        assertEquals(first.id, exception.orderId)
        assertEquals(1, orderRepository.count())
        assertEquals(setOf(first.id), inventory.reserved.keys)
    }

    /** The key is scoped to the buyer: another buyer's key never returns someone else's order. */
    @Test
    fun `should create another order when another buyer sends the same key`() {
        catalog.add(aPurchasableLot())

        val mine = service.create(aCreateOrderCommand(userId = USER_ID, idempotencyKey = IDEMPOTENCY_KEY))
        val theirs = service.create(aCreateOrderCommand(userId = UUID.randomUUID(), idempotencyKey = IDEMPOTENCY_KEY))

        assertNotEquals(mine.id, theirs.id)
        assertEquals(2, orderRepository.count())
    }

    /**
     * The race: a twin request (double click) committed between this request's lookup by key and its save.
     * The save breaks the unique key, and the answer is the twin's order, not an error.
     *
     * The fake inventory has no rollback, so this test does not check the loser's reservation; the real rollback is
     * proven in `OrderConcurrencyTest`.
     */
    @Test
    fun `should return the twin's order when a twin request saved first`() {
        catalog.add(aPurchasableLot())
        val twin = aTwinOrder(items = listOf(aPlacedItem(quantity = 2)))
        orderRepository.letTwinWinNextSave(twin)

        val order = service.create(aCreateOrderCommand(items = listOf(anItem(quantity = 2)), idempotencyKey = IDEMPOTENCY_KEY))

        assertEquals(twin.id, order.id)
        assertEquals(AwaitingPayment, order.state)
        assertEquals(1, orderRepository.count())
    }

    @Test
    fun `should refuse the request when a twin with other items saved first`() {
        catalog.add(aPurchasableLot())
        val twin = aTwinOrder(items = listOf(aPlacedItem(quantity = 3)))
        orderRepository.letTwinWinNextSave(twin)

        val exception = assertFailsWith<IdempotencyKeyReusedException> {
            service.create(aCreateOrderCommand(items = listOf(anItem(quantity = 2)), idempotencyKey = IDEMPOTENCY_KEY))
        }

        assertEquals(twin.id, exception.orderId)
        assertEquals(1, orderRepository.count())
    }

    /** The order the twin request created: same buyer, same key, its tickets held. */
    private fun aTwinOrder(items: List<PlacedItem>) =
        Order.place(userId = USER_ID, items = items, idempotencyKey = IDEMPOTENCY_KEY)
            .apply { apply(OrderEvent.StockReserved) }

    private fun assertNothingSavedOrHeld() {
        assertEquals(0, orderRepository.count())
        assertTrue(inventory.reserved.isEmpty())
    }
}
