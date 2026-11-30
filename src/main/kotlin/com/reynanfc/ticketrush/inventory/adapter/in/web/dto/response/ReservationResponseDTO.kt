package com.reynanfc.ticketrush.inventory.adapter.`in`.web.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "Tickets of one lot held for an order until expiresAt.")
data class ReservationResponseDTO(
    @field:Schema(description = "Reservation id.", example = "5d6e7f80-9a1b-4c2d-8e3f-405162738495")
    val id: UUID,

    @field:Schema(description = "Order that holds the tickets.", example = "00000000-0000-0000-0000-00000000c001")
    val orderId: UUID,

    @field:Schema(description = "Lot id.", example = "00000000-0000-0000-0000-00000000a001")
    val lotId: UUID,

    @field:Schema(description = "Number of tickets held.", example = "2")
    val quantity: Int,

    @field:Schema(description = "Reservation status. Always PENDING right after reserving.", example = "PENDING")
    val status: String,

    @field:Schema(description = "When the tickets go back to the stock if the order is not paid, ISO-8601 in UTC.", example = "2026-12-05T18:10:00Z")
    val expiresAt: Instant,
)
