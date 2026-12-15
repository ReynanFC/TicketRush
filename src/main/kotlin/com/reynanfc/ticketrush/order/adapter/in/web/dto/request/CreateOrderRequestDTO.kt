package com.reynanfc.ticketrush.order.adapter.`in`.web.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.NotEmpty
import java.util.UUID

/**
 * Body of POST /orders. Only the shape is checked here (400); the rules of ADR 0005 (one event, each sector once,
 * at most 4 tickets) belong to the order's domain and come back as 422.
 */
@Schema(description = "Tickets the buyer wants. All items are held or none is.")
data class CreateOrderRequestDTO(
    @field:Schema(description = "Buyer. Comes in the body until the identity-service exists (ADR 0006).", example = "00000000-0000-0000-0000-00000000d001", requiredMode = Schema.RequiredMode.REQUIRED)
    val userId: UUID,

    @field:Schema(description = "One item per lot, all from the same event, each sector once, at most 4 tickets in total.", requiredMode = Schema.RequiredMode.REQUIRED)
    @field:NotEmpty
    @field:Valid
    val items: List<OrderItemRequestDTO>,
)
