package com.reynanfc.ticketrush.order.application.service

import com.reynanfc.ticketrush.order.domain.exception.ConcurrentOrderUpdateException
import com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException
import com.reynanfc.ticketrush.order.domain.exception.OrderTransitionNotAllowedException
import com.reynanfc.ticketrush.order.domain.state.Cancelled
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import com.reynanfc.ticketrush.order.domain.state.Paid
import com.reynanfc.ticketrush.order.fakes.FakeInventoryReservations
import com.reynanfc.ticketrush.order.fakes.InMemoryOrderRepository
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOrderAwaitingPayment
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Unit tests for [CancelOrderService], with fakes for the repository and the inventory:
 * - an order AwaitingPayment is saved Cancelled and its reservations are released;
 * - an unknown order, or one in another state, is an error and nothing is released;
 * - the order is saved **before** the inventory is called (#37): when another request changed it first, the save
 *   fails and the reservations are never touched.
 */
class CancelOrderServiceTest {

    private val orderRepository = InMemoryOrderRepository()
    private val inventory = FakeInventoryReservations()

    private val service = CancelOrderService(orderRepository, OrderActionExecutor(inventory))

    @Test
    fun `should save the order as cancelled`() {
        val order = anOrderAwaitingPayment().also(orderRepository::save)

        val cancelled = service.cancel(order.id)

        assertEquals(Cancelled, cancelled.state)
        assertEquals(Cancelled, assertNotNull(orderRepository.findById(order.id)).state)
    }

    @Test
    fun `should release the reservations of the order`() {
        val order = anOrderAwaitingPayment().also(orderRepository::save)

        service.cancel(order.id)

        assertEquals(listOf(order.id), inventory.released)
    }

    @Test
    fun `should fail when the order does not exist`() {
        val orderId = UUID.randomUUID()

        val exception = assertFailsWith<OrderNotFoundException> { service.cancel(orderId) }

        assertEquals(orderId, exception.orderId)
    }

    @Test
    fun `should refuse to cancel a paid order and release nothing`() {
        val order = anOrderAwaitingPayment().apply { apply(OrderEvent.PaymentConfirmed) }.also(orderRepository::save)

        val exception = assertFailsWith<OrderTransitionNotAllowedException> { service.cancel(order.id) }

        assertEquals(Paid, exception.state)
        assertEquals(OrderEvent.CancelRequested, exception.event)
        assertTrue(inventory.released.isEmpty())
        assertEquals(Paid, assertNotNull(orderRepository.findById(order.id)).state)
    }

    @Test
    fun `should refuse to cancel the same order twice`() {
        val order = anOrderAwaitingPayment().also(orderRepository::save)
        service.cancel(order.id)

        assertFailsWith<OrderTransitionNotAllowedException> { service.cancel(order.id) }

        assertEquals(1, inventory.released.size)
    }

    @Test
    fun `should not release anything when the order changed concurrently`() {
        val order = anOrderAwaitingPayment().also(orderRepository::save)
        orderRepository.failNextSaveWithConflict()

        assertFailsWith<ConcurrentOrderUpdateException> { service.cancel(order.id) }

        assertTrue(inventory.released.isEmpty())
    }
}
