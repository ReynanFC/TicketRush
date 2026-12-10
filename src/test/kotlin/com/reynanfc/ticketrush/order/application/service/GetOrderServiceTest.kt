package com.reynanfc.ticketrush.order.application.service

import com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException
import com.reynanfc.ticketrush.order.domain.state.AwaitingPayment
import com.reynanfc.ticketrush.order.fakes.InMemoryOrderRepository
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOrderAwaitingPayment
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Unit tests for [GetOrderService], with the in-memory repository. */
class GetOrderServiceTest {

    private val orderRepository = InMemoryOrderRepository()
    private val service = GetOrderService(orderRepository)

    @Test
    fun `should return the saved order`() {
        val order = anOrderAwaitingPayment().also(orderRepository::save)

        val found = service.get(order.id)

        assertEquals(order.id, found.id)
        assertEquals(AwaitingPayment, found.state)
        assertEquals(order.totalCents, found.totalCents)
    }

    @Test
    fun `should fail when the order does not exist`() {
        val orderId = UUID.randomUUID()

        val exception = assertFailsWith<OrderNotFoundException> { service.get(orderId) }

        assertEquals(orderId, exception.orderId)
    }
}
