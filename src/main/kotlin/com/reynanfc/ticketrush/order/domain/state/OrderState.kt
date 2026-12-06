package com.reynanfc.ticketrush.order.domain.state

import com.reynanfc.ticketrush.order.domain.state.OrderAction.ConfirmReservations
import com.reynanfc.ticketrush.order.domain.state.OrderAction.ReleaseReservations
import com.reynanfc.ticketrush.order.domain.state.OrderEvent.CancelRequested
import com.reynanfc.ticketrush.order.domain.state.OrderEvent.PaymentConfirmed
import com.reynanfc.ticketrush.order.domain.state.OrderEvent.ReservationsExpired
import com.reynanfc.ticketrush.order.domain.state.OrderEvent.StockRejected
import com.reynanfc.ticketrush.order.domain.state.OrderEvent.StockReserved

/**
 * State pattern (ADR 0006): each state decides its own transitions.
 *
 * ```
 * Created ──StockReserved──► AwaitingPayment ──PaymentConfirmed──► Paid          (ConfirmReservations)
 *    │                            │       │
 *    └──StockRejected──► Rejected │       └──CancelRequested──► Cancelled       (ReleaseReservations)
 *                                 └──ReservationsExpired──► Expired            (no action: stock already back)
 * ```
 *
 * Any other event is ignored via [Transition.ignore].
 * [Paid], [Expired], [Cancelled], and [Rejected] are final states: they ignore everything.
 */

sealed interface OrderState {

    fun on(event: OrderEvent): Transition
}

data object Created : OrderState {
    override fun on(event: OrderEvent): Transition = when(event) {
        StockReserved -> Transition(next = AwaitingPayment)
        StockRejected -> Transition(next = Rejected)
        else -> Transition.ignore(this)
    }
}

data object AwaitingPayment : OrderState {
    override fun on(event: OrderEvent): Transition = when(event) {
        PaymentConfirmed -> Transition(next = Paid, actions = listOf(ConfirmReservations))
        CancelRequested -> Transition(next = Cancelled, actions = listOf(ReleaseReservations))
        ReservationsExpired -> Transition(next = Expired)
        else -> Transition.ignore(this)
    }
}

data object Paid : OrderState {
    override fun on(event: OrderEvent): Transition = Transition.ignore(this)
}

data object Expired : OrderState {
    override fun on(event: OrderEvent): Transition = Transition.ignore(this)
}

data object Cancelled : OrderState {
    override fun on(event: OrderEvent): Transition = Transition.ignore(this)
}

data object Rejected : OrderState {
    override fun on(event: OrderEvent): Transition = Transition.ignore(this)
}
