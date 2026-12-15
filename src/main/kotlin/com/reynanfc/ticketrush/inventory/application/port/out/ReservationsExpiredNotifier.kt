package com.reynanfc.ticketrush.inventory.application.port.out

import java.util.UUID

/**
 * Output port: tells the rest of the system that the reservations of an order expired.
 * The core only says "they expired"; how it travels (Spring event today, outbox in step 5) is the adapter's job,
 * like the catalog's `EventPublishedNotifier`.
 */
interface ReservationsExpiredNotifier {

    fun notifyExpired(orderId: UUID)
}
