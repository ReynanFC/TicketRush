package com.reynanfc.ticketrush.order.domain.model

import com.reynanfc.ticketrush.order.domain.state.Expired
import com.reynanfc.ticketrush.order.domain.state.OrderAction
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import com.reynanfc.ticketrush.order.domain.state.Paid
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit tests for [Order.apply], the aggregate driving the order state machine (ADR 0006).
 *
 * `OrderStateTest` proves each state's decision. These tests prove that the [Order] keeps the next state
 * and hands the `Transition` back to the caller:
 * - a real transition moves the order and carries the actions;
 * - an unexpected event keeps the state and comes back `ignored`;
 * - a final state is never left.
 *
 * Each test reaches its starting state by applying events, as in production.
 */
class OrderApplyTest {

    @Test
    fun `should move to the next state and return the actions`() {
        val order = anOrder()
        order.apply(OrderEvent.StockReserved)

        val transition = order.apply(OrderEvent.PaymentConfirmed)

        assertEquals(Paid, order.state)
        assertEquals(listOf(OrderAction.ConfirmReservations), transition.actions)
    }

    @Test
    fun `should keep the state when the event is ignored`() {
        val order = anOrder()
        order.apply(OrderEvent.StockReserved)
        order.apply(OrderEvent.PaymentConfirmed)

        val transition = order.apply(OrderEvent.CancelRequested)

        assertEquals(Paid, order.state)
        assertTrue(transition.ignored)
        assertTrue(transition.actions.isEmpty())
    }

    @Test
    fun `should never leave a final state`() {
        val order = anOrder()
        order.apply(OrderEvent.StockReserved)
        order.apply(OrderEvent.ReservationsExpired)

        val transition = order.apply(OrderEvent.PaymentConfirmed)

        assertEquals(Expired, order.state)
        assertTrue(transition.actions.isEmpty())
    }
}
