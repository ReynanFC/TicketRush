package com.reynanfc.ticketrush.order.application.service

import com.reynanfc.ticketrush.inventory.api.InventoryReservations
import com.reynanfc.ticketrush.order.domain.state.OrderAction
import java.util.UUID

/**
 * Runs the actions a [com.reynanfc.ticketrush.order.domain.state.Transition] asks for, through the inventory's
 * facade. The state decides; this class does (ADR 0006). Shared by pay, cancel and, in #36, the expiration listener.
 */
class OrderActionExecutor(
    private val inventoryReservations: InventoryReservations,
) {

    /**
     * Runs every action in order, for the order [orderId].
     *
     * @throws com.reynanfc.ticketrush.inventory.api.ReservationsNotConfirmableException from
     * [InventoryReservations.confirm], untouched: the caller decides what it means
     */
    fun execute(orderId: UUID, actions: List<OrderAction>) {
        actions.forEach { action ->
            when (action) {
                OrderAction.ConfirmReservations -> inventoryReservations.confirm(orderId)
                OrderAction.ReleaseReservations -> inventoryReservations.release(orderId)
            }
        }
    }
}
