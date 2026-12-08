package com.reynanfc.ticketrush.order.application.service

import com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException
import com.reynanfc.ticketrush.order.domain.state.Cancelled
import com.reynanfc.ticketrush.order.domain.state.Expired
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
 * Unit tests for [ExpireOrderService], with fakes for the repository and the inventory:
 * - an order AwaitingPayment is saved Expired, and nothing is released (the inventory already gave the tickets back);
 * - a repeated or late expiration is ignored without an error: unlike pay and cancel, it is a message, not a command;
 * - an unknown order is an error.
 *
 * The real AFTER_COMMIT listener and its new transaction are tested in `OrderExpirationIntegrationTest`.
 */
class ExpireOrderServiceTest {

    private val orderRepository = InMemoryOrderRepository()
    private val inventory = FakeInventoryReservations()

    private val service = ExpireOrderService(orderRepository, OrderActionExecutor(inventory))

    @Test
    fun `should save the order as expired`() {
        val order = anOrderAwaitingPayment().also(orderRepository::save)

        service.expire(order.id)

        assertEquals(Expired, assertNotNull(orderRepository.findById(order.id)).state)
    }

    @Test
    fun `should not release or confirm anything`() {
        val order = anOrderAwaitingPayment().also(orderRepository::save)

        service.expire(order.id)

        assertTrue(inventory.released.isEmpty())
        assertTrue(inventory.confirmed.isEmpty())
    }

    @Test
    fun `should ignore a repeated expiration without an error`() {
        val order = anOrderAwaitingPayment().also(orderRepository::save)
        service.expire(order.id)

        service.expire(order.id)

        assertEquals(Expired, assertNotNull(orderRepository.findById(order.id)).state)
    }

    /** Should not happen (the inventory never expires a CONFIRMED reservation), but a stray message must not undo a sale. */
    @Test
    fun `should leave a paid order paid`() {
        val order = anOrderAwaitingPayment().apply { apply(OrderEvent.PaymentConfirmed) }.also(orderRepository::save)

        service.expire(order.id)

        assertEquals(Paid, assertNotNull(orderRepository.findById(order.id)).state)
    }

    @Test
    fun `should leave a cancelled order cancelled`() {
        val order = anOrderAwaitingPayment().apply { apply(OrderEvent.CancelRequested) }.also(orderRepository::save)

        service.expire(order.id)

        assertEquals(Cancelled, assertNotNull(orderRepository.findById(order.id)).state)
    }

    @Test
    fun `should fail when the order does not exist`() {
        val orderId = UUID.randomUUID()

        val exception = assertFailsWith<OrderNotFoundException> { service.expire(orderId) }

        assertEquals(orderId, exception.orderId)
    }
}
