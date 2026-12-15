package com.reynanfc.ticketrush.order.adapter.`in`.web.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Positive
import java.util.UUID

@Schema(description = "How many tickets of one lot. The price comes from the catalog, never from the request.")
data class OrderItemRequestDTO(
    @field:Schema(description = "Lot id (from the catalog).", example = "00000000-0000-0000-0000-00000000a001", requiredMode = Schema.RequiredMode.REQUIRED)
    val lotId: UUID,

    @field:Schema(description = "Number of tickets.", example = "2", requiredMode = Schema.RequiredMode.REQUIRED, minimum = "1")
    @field:Positive
    val quantity: Int,
)
