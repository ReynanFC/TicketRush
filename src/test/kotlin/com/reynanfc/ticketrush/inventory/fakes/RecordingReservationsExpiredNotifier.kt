package com.reynanfc.ticketrush.inventory.fakes

import com.reynanfc.ticketrush.inventory.application.port.out.ReservationsExpiredNotifier
import java.util.UUID

/** Fake [ReservationsExpiredNotifier]: records the orders it was told about, in call order. */
class RecordingReservationsExpiredNotifier : ReservationsExpiredNotifier {

    val notified = mutableListOf<UUID>()

    override fun notifyExpired(orderId: UUID) {
        notified += orderId
    }
}
