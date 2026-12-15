package com.reynanfc.ticketrush.order.adapter.`in`.web.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "One lot of the order, with the price it was sold for.")
data class OrderItemResponseDTO(
    @field:Schema(description = "Sector id.", example = "00000000-0000-0000-0000-00000000b001")
    val sectorId: UUID,

    @field:Schema(description = "Lot id.", example = "00000000-0000-0000-0000-00000000a001")
    val lotId: UUID,

    @field:Schema(description = "Number of tickets.", example = "2")
    val quantity: Int,

    @field:Schema(description = "Price of one ticket when the order was placed, in cents.", example = "15000")
    val unitPriceCents: Long,

    @field:Schema(description = "unitPriceCents x quantity, in cents.", example = "30000")
    val totalCents: Long,
)
