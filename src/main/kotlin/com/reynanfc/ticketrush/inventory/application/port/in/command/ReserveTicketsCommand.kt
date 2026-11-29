package com.reynanfc.ticketrush.inventory.application.port.`in`.command

import java.util.UUID

// One order can hold tickets from several lots (one per sector, see #21). All of them are reserved or none is.
data class ReserveTicketsCommand(
    val orderId: UUID,
    val items: List<Item>,
) {
    init {
        require(items.isNotEmpty()) { "Items must not be empty" }
    }

    data class Item(
        val lotId: UUID,
        val quantity: Int,
    )
}
