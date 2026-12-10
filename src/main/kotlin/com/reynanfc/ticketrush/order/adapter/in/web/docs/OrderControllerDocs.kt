package com.reynanfc.ticketrush.order.adapter.`in`.web.docs

import com.reynanfc.ticketrush.order.adapter.`in`.web.dto.request.CreateOrderRequestDTO
import com.reynanfc.ticketrush.order.adapter.`in`.web.dto.response.OrderResponseDTO
import com.reynanfc.ticketrush.shared.adapter.`in`.web.dto.error.ErrorResponseDTO
import com.reynanfc.ticketrush.shared.adapter.`in`.web.dto.error.ValidationErrorResponseDTO
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.headers.Header
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ResponseEntity
import java.util.UUID

/**
 * OpenAPI documentation of OrderController.
 * Error bodies: ValidationErrorResponseDTO / ErrorResponseDTO (400, GlobalExceptionHandler) and
 * ErrorResponseDTO (404, 409, 422, 503, OrderExceptionHandler).
 */
@Tag(name = "Orders", description = "Buy tickets: create the order, pay it (fake payment) or cancel it.")
interface OrderControllerDocs {

    @Operation(
        summary = "Create an order",
        description = """
Looks up the lots in the catalog, checks the rules of the order and holds the tickets for **10 minutes**.

- Enough tickets: the order is **AWAITING_PAYMENT**. Pay it before the 10 minutes, or it becomes **EXPIRED**.
- Not enough tickets in a lot: the order is still created, as **REJECTED**, and nothing is held.

The prices come from the catalog, never from the request.""",
    )
    @ApiResponse(responseCode = "201", description = "Order created: AWAITING_PAYMENT, or REJECTED for lack of tickets. Location points to it.")
    @ApiResponse(
        responseCode = "400",
        description = "Invalid body: no items, quantity below 1 or malformed JSON.",
        content = [Content(mediaType = JSON, schema = Schema(implementation = ValidationErrorResponseDTO::class))],
    )
    @ApiResponse(
        responseCode = "422",
        description = "A lot does not exist or is not on sale, items from more than one event, the same sector twice, or more than 4 tickets.",
        content = [Content(mediaType = JSON, schema = Schema(implementation = ErrorResponseDTO::class))],
    )
    @ApiResponse(
        responseCode = "503",
        description = "A lot is too disputed right now. Try again after the seconds in Retry-After.",
        headers = [Header(name = "Retry-After", description = "Seconds to wait before trying again.")],
        content = [Content(mediaType = JSON, schema = Schema(implementation = ErrorResponseDTO::class))],
    )
    fun create(request: CreateOrderRequestDTO): ResponseEntity<OrderResponseDTO>

    @Operation(summary = "Get an order", description = "The order as it is now, including its status.")
    @ApiResponse(responseCode = "200", description = "The order.")
    @ApiResponse(
        responseCode = "404",
        description = "No order with this id.",
        content = [Content(mediaType = JSON, schema = Schema(implementation = ErrorResponseDTO::class))],
    )
    fun get(orderId: UUID): ResponseEntity<OrderResponseDTO>

    @Operation(
        summary = "Pay an order (fake)",
        description = "Simulates a successful payment: the order becomes **PAID** and its tickets are sold. " +
            "There is no real payment until the payment-service exists.",
    )
    @ApiResponse(responseCode = "200", description = "Order paid.")
    @ApiResponse(
        responseCode = "404",
        description = "No order with this id.",
        content = [Content(mediaType = JSON, schema = Schema(implementation = ErrorResponseDTO::class))],
    )
    @ApiResponse(
        responseCode = "409",
        description = "The order is not AWAITING_PAYMENT, its 10 minutes ran out, or it was changed by another request at the same time.",
        content = [Content(mediaType = JSON, schema = Schema(implementation = ErrorResponseDTO::class))],
    )
    fun pay(orderId: UUID): ResponseEntity<OrderResponseDTO>

    @Operation(summary = "Cancel an order", description = "Gives up before paying: the order becomes **CANCELLED** and its tickets go back on sale.")
    @ApiResponse(responseCode = "200", description = "Order cancelled.")
    @ApiResponse(
        responseCode = "404",
        description = "No order with this id.",
        content = [Content(mediaType = JSON, schema = Schema(implementation = ErrorResponseDTO::class))],
    )
    @ApiResponse(
        responseCode = "409",
        description = "The order is not AWAITING_PAYMENT, or it was changed by another request at the same time.",
        content = [Content(mediaType = JSON, schema = Schema(implementation = ErrorResponseDTO::class))],
    )
    fun cancel(orderId: UUID): ResponseEntity<OrderResponseDTO>
}

private const val JSON = "application/json"
