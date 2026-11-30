package com.reynanfc.ticketrush.inventory.adapter.`in`.web.docs

import com.reynanfc.ticketrush.inventory.adapter.`in`.web.dto.request.ReserveTicketsRequestDTO
import com.reynanfc.ticketrush.inventory.adapter.`in`.web.dto.response.ReservationResponseDTO
import com.reynanfc.ticketrush.shared.adapter.`in`.web.dto.error.ErrorResponseDTO
import com.reynanfc.ticketrush.shared.adapter.`in`.web.dto.error.ValidationErrorResponseDTO
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.headers.Header
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ResponseEntity

// OpenAPI documentation of ReservationController.
// Error bodies: ValidationErrorResponseDTO / ErrorResponseDTO (400, GlobalExceptionHandler) and
// ErrorResponseDTO (404, 409, 503, InventoryExceptionHandler).
@Tag(
    name = "Reservations",
    description = "Temporary: holds tickets for an order. From step 4 on, POST /orders does this.",
)
interface ReservationControllerDocs {

    @Operation(
        summary = "Reserve tickets for an order",
        description = """
Holds the tickets of every item for 10 minutes, as **PENDING** reservations. All items are reserved or none is.

A lot can appear only once in the request.""",
    )
    @ApiResponse(responseCode = "201", description = "Tickets held: one reservation per item.")
    @ApiResponse(
        responseCode = "400",
        description = "Invalid body: no items, quantity below 1, the same lot twice or malformed JSON.",
        content = [Content(mediaType = JSON, schema = Schema(implementation = ValidationErrorResponseDTO::class))],
    )
    @ApiResponse(
        responseCode = "404",
        description = "A lot has no stock (it does not exist or its event was not published).",
        content = [Content(mediaType = JSON, schema = Schema(implementation = ErrorResponseDTO::class))],
    )
    @ApiResponse(
        responseCode = "409",
        description = "Not enough tickets in a lot, or the order already has a reservation.",
        content = [Content(mediaType = JSON, schema = Schema(implementation = ErrorResponseDTO::class))],
    )
    @ApiResponse(
        responseCode = "503",
        description = "A lot is too disputed right now. Try again after the seconds in Retry-After.",
        headers = [Header(name = "Retry-After", description = "Seconds to wait before trying again.")],
        content = [Content(mediaType = JSON, schema = Schema(implementation = ErrorResponseDTO::class))],
    )
    fun reserve(request: ReserveTicketsRequestDTO): ResponseEntity<List<ReservationResponseDTO>>
}

private const val JSON = "application/json"
