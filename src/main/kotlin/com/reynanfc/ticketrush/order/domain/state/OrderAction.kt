package com.reynanfc.ticketrush.order.domain.state

/**
 * What the use case must do after a transition.
 *
 * The state only decides; the use case runs the action through a port (the inventory facade, #33).
 * This keeps the domain without dependencies.
 */
sealed interface OrderAction {

    /** Turn the order's reservations into CONFIRMED: the tickets are sold. */
    data object ConfirmReservations : OrderAction

    /** Give the order's reservations back to the stock. */
    data object ReleaseReservations : OrderAction
}
