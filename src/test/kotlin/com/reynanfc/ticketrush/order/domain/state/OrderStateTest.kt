package com.reynanfc.ticketrush.order.domain.state

import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Unit tests for the [OrderState] machine (ADR 0006).
 *
 * Each state is a plain object, so each test calls `state.on(event)` and checks the whole [Transition]
 * (`next`, `actions`, `ignored`), with no [Order][com.reynanfc.ticketrush.order.domain.model.Order] involved:
 * - each arrow of the diagram goes to the right state with the right [OrderAction]s;
 * - an event the state does not expect is ignored;
 * - the final states ([Paid], [Expired], [Cancelled], [Rejected]) ignore every [OrderEvent].
 *
 * `OrderApplyTest` proves that the order keeps what the state decides.
 */
class OrderStateTest {
    // Created
    @Test
    fun `Created should move to AwaitingPayment when the stock is reserved`() {
        val transition = Created.on(OrderEvent.StockReserved)

        assertEquals(AwaitingPayment, transition.next)
        assertEquals(emptyList(), transition.actions)
        assertFalse(transition.ignored)
    }

    @Test
    fun `Created should move to Rejected when the stock is rejected`() {
        val transition = Created.on(OrderEvent.StockRejected)

        assertEquals(Rejected, transition.next)
        assertEquals(emptyList(), transition.actions)
        assertFalse(transition.ignored)
    }

    @Test
    fun `Created should ignore an event it does not expect`() {
        val transition = Created.on(OrderEvent.PaymentConfirmed)

        assertEquals(Created, transition.next)
        assertEquals(emptyList(), transition.actions)
        assertTrue(transition.ignored)
    }

    // AwaitingPayment
    @Test
    fun `AwaitingPayment should move to Paid and confirm the reservations when the payment is confirmed`() {
        val transition = AwaitingPayment.on(OrderEvent.PaymentConfirmed)

        assertEquals(Paid, transition.next)
        assertEquals(listOf(OrderAction.ConfirmReservations), transition.actions)
        assertFalse(transition.ignored)
    }

    @Test
    fun `AwaitingPayment should move to Cancelled and release the reservations when the buyer cancels`() {
        val transition = AwaitingPayment.on(OrderEvent.CancelRequested)

        assertEquals(Cancelled, transition.next)
        assertEquals(listOf(OrderAction.ReleaseReservations), transition.actions)
        assertFalse(transition.ignored)
    }

    @Test
    fun `AwaitingPayment should move to Expired without actions when the reservations expire`() {
        val transition = AwaitingPayment.on(OrderEvent.ReservationsExpired)

        assertEquals(Expired, transition.next)
        assertEquals(emptyList(), transition.actions)
        assertFalse(transition.ignored)
    }

    @Test
    fun `AwaitingPayment should ignore a duplicate StockReserved`() {
        val transition = AwaitingPayment.on(OrderEvent.StockReserved)

        assertEquals(AwaitingPayment, transition.next)
        assertEquals(emptyList(), transition.actions)
        assertTrue(transition.ignored)
    }

    // One case per (final state, event): a failure names the exact pair, and the others still run.
    // sealedSubclasses picks up a new event automatically.
    @ParameterizedTest(name = "{0} should ignore {1}")
    @MethodSource("finalStatesAndEvents")
    fun `final states should ignore every event`(state: OrderState, event: OrderEvent) {
        val transition = state.on(event)

        assertEquals(state, transition.next)
        assertEquals(emptyList(), transition.actions)
        assertTrue(transition.ignored)
    }

    companion object {
        private val FINAL_STATES = listOf(Paid, Expired, Cancelled, Rejected)

        @JvmStatic
        fun finalStatesAndEvents(): List<Arguments> =
            FINAL_STATES.flatMap { state ->
                OrderEvent::class.sealedSubclasses.map { Arguments.of(state, it.objectInstance!!) }
            }
    }
}
