package com.reynanfc.ticketrush.order.application.service

import com.reynanfc.ticketrush.order.domain.state.OrderAction
import com.reynanfc.ticketrush.order.fakes.FakeInventoryReservations
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit tests for [OrderActionExecutor]: each [OrderAction] becomes exactly one call to the inventory's facade.
 */
class OrderActionExecutorTest {

    private val inventory = FakeInventoryReservations()
    private val executor = OrderActionExecutor(inventory)

    private val orderId = UUID.randomUUID()

    @Test
    fun `should confirm the reservations of the order`() {
        executor.execute(orderId, listOf(OrderAction.ConfirmReservations))

        assertEquals(listOf(orderId), inventory.confirmed)
        assertTrue(inventory.released.isEmpty())
    }

    @Test
    fun `should release the reservations of the order`() {
        executor.execute(orderId, listOf(OrderAction.ReleaseReservations))

        assertEquals(listOf(orderId), inventory.released)
        assertTrue(inventory.confirmed.isEmpty())
    }

    @Test
    fun `should call nothing when there are no actions`() {
        executor.execute(orderId, emptyList())

        assertTrue(inventory.confirmed.isEmpty())
        assertTrue(inventory.released.isEmpty())
    }
}
