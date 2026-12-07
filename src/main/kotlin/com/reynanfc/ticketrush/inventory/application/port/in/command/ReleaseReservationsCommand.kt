package com.reynanfc.ticketrush.inventory.application.port.`in`.command

import java.util.UUID

/** Give the tickets held for [orderId] back to the stock. */
data class ReleaseReservationsCommand(
    val orderId: UUID,
)
