package com.reynanfc.ticketrush.order.adapter.`in`.web.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "An order and where it is in its life (ADR 0006).")
data class OrderResponseDTO(
    @field:Schema(description = "Order id.", example = "3f2a1b4c-5d6e-4f70-8a9b-0c1d2e3f4a5b")
    val id: UUID,

    @field:Schema(description = "Buyer.", example = "00000000-0000-0000-0000-00000000d001")
    val userId: UUID,

    @field:Schema(description = "Event of every item.", example = "00000000-0000-0000-0000-00000000e001")
    val eventId: UUID,

    @field:Schema(
        description = "AWAITING_PAYMENT (tickets held for 10 minutes), PAID, CANCELLED, EXPIRED or REJECTED (not enough tickets).",
        example = "AWAITING_PAYMENT",
        allowableValues = ["CREATED", "AWAITING_PAYMENT", "PAID", "CANCELLED", "EXPIRED", "REJECTED"],
    )
    val status: String,

    @field:Schema(description = "Sum of the items, in cents.", example = "30000")
    val totalCents: Long,

    val items: List<OrderItemResponseDTO>,
)
