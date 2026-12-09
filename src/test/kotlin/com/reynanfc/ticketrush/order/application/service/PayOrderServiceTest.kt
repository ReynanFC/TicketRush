package com.reynanfc.ticketrush.order.application.service

import com.reynanfc.ticketrush.inventory.api.ReservationsNotConfirmableException
import com.reynanfc.ticketrush.order.domain.exception.ConcurrentOrderUpdateException
import com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException
import com.reynanfc.ticketrush.order.domain.exception.OrderTransitionNotAllowedException
import com.reynanfc.ticketrush.order.domain.exception.PaymentTooLateException
import com.reynanfc.ticketrush.order.domain.state.Cancelled
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import com.reynanfc.ticketrush.order.domain.state.Paid
import com.reynanfc.ticketrush.order.fakes.FakeInventoryReservations
import com.reynanfc.ticketrush.order.fakes.InMemoryOrderRepository
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOrder
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOrderAwaitingPayment
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Unit tests for [PayOrderService], with fakes for the repository and the inventory:
 * - an order AwaitingPayment is saved Paid and its reservations are confirmed;
 * - an unknown order, or one in another state, is an error and nothing is confirmed;
 * - reservations the inventory already expired become [PaymentTooLateException];
 * - the order is saved **before** the inventory is called (#37): when another request changed it first, the save
 *   fails and the reservations are never touched.
 *
 * The rollback of a refused payment needs a real transaction: see `PayAndCancelOrderIntegrationTest`.
 */
class PayOrderServiceTest {

    private val orderRepository = InMemoryOrderRepository()
    private val inventory = FakeInventoryReservations()

    private val service = PayOrderService(orderRepository, OrderActionExecutor(inventory))

    @Test
    fun `should save the order as paid`() {
        val order = anOrderAwaitingPayment().also(orderRepository::save)

        val paid = service.pay(order.id)

        assertEquals(Paid, paid.state)
        assertEquals(Paid, assertNotNull(orderRepository.findById(order.id)).state)
    }

    @Test
    fun `should confirm the reservations of the order`() {
        val order = anOrderAwaitingPayment().also(orderRepository::save)

        service.pay(order.id)

        assertEquals(listOf(order.id), inventory.confirmed)
    }

    @Test
    fun `should fail when the order does not exist`() {
        val orderId = UUID.randomUUID()

        val exception = assertFailsWith<OrderNotFoundException> { service.pay(orderId) }

        assertEquals(orderId, exception.orderId)
    }

    @Test
    fun `should refuse to pay a cancelled order and confirm nothing`() {
        val order = anOrderAwaitingPayment().apply { apply(OrderEvent.CancelRequested) }.also(orderRepository::save)

        val exception = assertFailsWith<OrderTransitionNotAllowedException> { service.pay(order.id) }

        assertEquals(Cancelled, exception.state)
        assertEquals(OrderEvent.PaymentConfirmed, exception.event)
        assertTrue(inventory.confirmed.isEmpty())
        assertEquals(Cancelled, assertNotNull(orderRepository.findById(order.id)).state)
    }

    @Test
    fun `should refuse to pay an order that never held its tickets`() {
        val order = anOrder().also(orderRepository::save)

        assertFailsWith<OrderTransitionNotAllowedException> { service.pay(order.id) }

        assertTrue(inventory.confirmed.isEmpty())
    }

    @Test
    fun `should refuse to pay the same order twice`() {
        val order = anOrderAwaitingPayment().also(orderRepository::save)
        service.pay(order.id)

        assertFailsWith<OrderTransitionNotAllowedException> { service.pay(order.id) }

        assertEquals(1, inventory.confirmed.size)
    }

    @Test
    fun `should fail as too late when the inventory already expired the reservations`() {
        val order = anOrderAwaitingPayment().also(orderRepository::save)
        inventory.expire(order.id)

        val exception = assertFailsWith<PaymentTooLateException> { service.pay(order.id) }

        assertEquals(order.id, exception.orderId)
        assertIs<ReservationsNotConfirmableException>(exception.cause)
    }

    @Test
    fun `should not confirm anything when the order changed concurrently`() {
        val order = anOrderAwaitingPayment().also(orderRepository::save)
        orderRepository.failNextSaveWithConflict()

        assertFailsWith<ConcurrentOrderUpdateException> { service.pay(order.id) }

        assertTrue(inventory.confirmed.isEmpty())
    }
}
