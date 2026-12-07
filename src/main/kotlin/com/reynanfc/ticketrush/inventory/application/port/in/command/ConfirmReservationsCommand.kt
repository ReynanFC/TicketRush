package com.reynanfc.ticketrush.inventory.application.port.`in`.command

import java.util.UUID

/** Sell the tickets held for [orderId]: every reservation of the order becomes CONFIRMED. */
data class ConfirmReservationsCommand(
    val orderId: UUID,
)
