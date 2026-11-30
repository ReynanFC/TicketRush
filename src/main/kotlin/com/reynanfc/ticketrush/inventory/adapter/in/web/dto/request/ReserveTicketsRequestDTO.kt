package com.reynanfc.ticketrush.inventory.adapter.`in`.web.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.NotEmpty
import java.util.UUID

// Body of POST /reservations. The same lot twice is a rule of the command (ReserveTicketsCommand's init) -> 400.
@Schema(description = "Tickets to hold for one order. All items are reserved or none is.")
data class ReserveTicketsRequestDTO(
    @field:Schema(description = "Order that will pay for the tickets.", example = "00000000-0000-0000-0000-00000000c001", requiredMode = Schema.RequiredMode.REQUIRED)
    val orderId: UUID,

    @field:Schema(description = "One item per lot. A lot cannot appear twice.", requiredMode = Schema.RequiredMode.REQUIRED)
    @field:NotEmpty
    @field:Valid
    val items: List<ReservationItemRequestDTO>,
)
