package com.reynanfc.ticketrush.inventory.api

import java.util.UUID

/**
 * Facade the other modules use to hold, sell and give back tickets, always by order (ADR 0006, section 4).
 * Public contract of the inventory: other modules import only this package, never its internals (ADR 0003).
 *
 * Every call **joins the caller's transaction** (propagation REQUIRED): creating the order and reserving is
 * all or nothing. A failure marks that transaction rollback-only, so the caller cannot catch it and carry on
 * in the same transaction; recording a rejected order needs a new one (#34).
 *
 * In step 6 these calls become the commands `inventory.reserve`, `inventory.confirm` and `inventory.release`.
 */
interface InventoryReservations {

    /**
     * Holds the tickets of every item for [orderId]: all of them or none.
     *
     * @throws StockUnavailableException if one of the lots does not have enough tickets left
     */
    fun reserve(orderId: UUID, items: List<Item>)

    /**
     * Sells the held tickets: every reservation of [orderId] goes from PENDING to CONFIRMED.
     * Confirming again is a no-op (the same message can arrive twice).
     *
     * @throws ReservationsNotConfirmableException if a reservation already expired or was released
     */
    fun confirm(orderId: UUID)

    /**
     * Gives the held tickets of [orderId] back to the stock. Reservations that already expired or were released
     * are left as they are, so releasing twice gives the tickets back only once.
     *
     * @throws ReservationsNotReleasableException if a reservation was already sold (CONFIRMED)
     */
    fun release(orderId: UUID)

    /** One lot of the order and how many tickets of it. */
    data class Item(
        val lotId: UUID,
        val quantity: Int,
    )
}
