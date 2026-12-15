package com.reynanfc.ticketrush.order.adapter.`in`.web

import com.reynanfc.ticketrush.order.adapter.`in`.web.docs.OrderControllerDocs
import com.reynanfc.ticketrush.order.adapter.`in`.web.dto.request.CreateOrderRequestDTO
import com.reynanfc.ticketrush.order.adapter.`in`.web.dto.response.OrderResponseDTO
import com.reynanfc.ticketrush.order.adapter.`in`.web.mapper.OrderWebMapper
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CancelOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CreateOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.GetOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.PayOrderUseCase
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.support.ServletUriComponentsBuilder
import java.net.URI
import java.util.UUID

/**
 * Input adapter: translates HTTP into the order's use cases. No business rules here, only HTTP concerns.
 * Replaces the temporary POST /reservations (#17): the front talks to the order, never to the inventory.
 * The OpenAPI documentation lives in [OrderControllerDocs].
 */
@RestController
@RequestMapping("/orders")
class OrderController(
    private val createOrderUseCase: CreateOrderUseCase,
    private val getOrderUseCase: GetOrderUseCase,
    private val payOrderUseCase: PayOrderUseCase,
    private val cancelOrderUseCase: CancelOrderUseCase,
) : OrderControllerDocs {

    /**
     * 201 with Location even for a REJECTED order: the order was created and recorded, only without tickets.
     *
     * A replay (same Idempotency-Key, same items) also answers 201 with the same order: the client gets the response
     * the first request would have given, so a retry looks exactly like a first try (#39).
     * A missing header is a 400 from Spring, and a key that is not a UUID is a 400 from GlobalExceptionHandler.
     */
    @PostMapping
    override fun create(
        @Valid @RequestBody request: CreateOrderRequestDTO,
        @RequestHeader(IDEMPOTENCY_KEY_HEADER) idempotencyKey: UUID,
    ): ResponseEntity<OrderResponseDTO> {
        val order = createOrderUseCase.create(OrderWebMapper.toCommand(request, idempotencyKey))
        return ResponseEntity.created(locationOf(order.id)).body(OrderWebMapper.toResponse(order))
    }

    @GetMapping("/{orderId}")
    override fun get(@PathVariable orderId: UUID): ResponseEntity<OrderResponseDTO> {
        return ResponseEntity.ok(OrderWebMapper.toResponse(getOrderUseCase.get(orderId)))
    }

    @PostMapping("/{orderId}/pay")
    override fun pay(@PathVariable orderId: UUID): ResponseEntity<OrderResponseDTO> {
        return ResponseEntity.ok(OrderWebMapper.toResponse(payOrderUseCase.pay(orderId)))
    }

    @PostMapping("/{orderId}/cancel")
    override fun cancel(@PathVariable orderId: UUID): ResponseEntity<OrderResponseDTO> {
        return ResponseEntity.ok(OrderWebMapper.toResponse(cancelOrderUseCase.cancel(orderId)))
    }

    /** Builds "<current request URL>/{id}": POST /orders → /orders/{id}. */
    private fun locationOf(id: UUID): URI =
        ServletUriComponentsBuilder.fromCurrentRequest()
            .path("/{id}")
            .buildAndExpand(id)
            .toUri()

    companion object {
        /** The name used by Stripe and by the IETF draft "The Idempotency-Key HTTP Header Field". */
        const val IDEMPOTENCY_KEY_HEADER = "Idempotency-Key"
    }
}
