package com.reynanfc.ticketrush.order.application.service

import com.reynanfc.ticketrush.inventory.api.InventoryReservations
import com.reynanfc.ticketrush.order.domain.exception.ItemsFromDifferentEventsException
import com.reynanfc.ticketrush.order.domain.exception.LotNotOnSaleException
import com.reynanfc.ticketrush.order.domain.exception.TooManyTicketsException
import com.reynanfc.ticketrush.order.domain.exception.UnknownLotsException
import com.reynanfc.ticketrush.order.domain.state.AwaitingPayment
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
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.LOT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.OTHER_EVENT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.SECTOR_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.USER_ID
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Unit tests for [CreateOrderService], with fakes for the catalog, the inventory, the repository and the
 * transactions:
 * - a lot on sale with stock: the order is saved AwaitingPayment, with the catalog's prices, and its tickets held;
 * - no stock: the order is saved REJECTED, in a second transaction, and nothing is held;
 * - a lot unknown or not on sale: an error, nothing saved or held. Why a lot is not on sale (unpublished event,
 *   outside its window) is the catalog's decision, tested in `PurchasableLotQueryServiceTest`;
 * - the rules of ADR 0005 (one event, at most 4 tickets) still apply before anything is held.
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

    private fun assertNothingSavedOrHeld() {
        assertEquals(0, orderRepository.count())
        assertTrue(inventory.reserved.isEmpty())
    }
}
