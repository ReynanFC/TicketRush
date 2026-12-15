package com.reynanfc.ticketrush.order.adapter.`in`.web.exception

import com.reynanfc.ticketrush.order.adapter.`in`.web.OrderController
import com.reynanfc.ticketrush.order.domain.exception.ConcurrentOrderUpdateException
import com.reynanfc.ticketrush.order.domain.exception.DuplicateIdempotencyKeyException
import com.reynanfc.ticketrush.order.domain.exception.DuplicateSectorException
import com.reynanfc.ticketrush.order.domain.exception.IdempotencyKeyReusedException
import com.reynanfc.ticketrush.order.domain.exception.ItemsFromDifferentEventsException
import com.reynanfc.ticketrush.order.domain.exception.LotNotOnSaleException
import com.reynanfc.ticketrush.order.domain.exception.OrderException
import com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException
import com.reynanfc.ticketrush.order.domain.exception.OrderTransitionNotAllowedException
import com.reynanfc.ticketrush.order.domain.exception.PaymentTooLateException
import com.reynanfc.ticketrush.order.domain.exception.TooManyTicketsException
import com.reynanfc.ticketrush.order.domain.exception.UnknownLotsException
import com.reynanfc.ticketrush.shared.adapter.`in`.web.dto.error.ErrorResponseDTO
import com.reynanfc.ticketrush.shared.adapter.`in`.web.exception.ErrorResponses.error
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.dao.CannotAcquireLockException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

/**
 * Business errors of the order. Only for the controllers in the order's web package (basePackageClasses), and asked
 * before GlobalExceptionHandler (@Order), which handles invalid input and unexpected errors.
 * Same shape as CatalogExceptionHandler.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackageClasses = [OrderController::class])
class OrderExceptionHandler {

    /**
     * OrderException is sealed, so this `when` is exhaustive: a new exception in the domain does not compile until it
     * gets a status here.
     *
     * 404 for an order that does not exist; 422 for a request that breaks a rule of the order (ADR 0005) or points to
     * lots that cannot be bought, or that reuses an Idempotency-Key for other items; 409 for a request that clashes
     * with the order's current state or with another request (wrong state, too late, concurrent change).
     *
     * DuplicateIdempotencyKeyException is handled inside CreateOrderService and should never get here. If it does,
     * it still means "another request with this key won", so 409 rather than a 500.
     */
    @ExceptionHandler(OrderException::class)
    fun handleOrder(ex: OrderException, request: HttpServletRequest): ResponseEntity<ErrorResponseDTO> {
        val status = when (ex) {
            is OrderNotFoundException -> HttpStatus.NOT_FOUND
            is TooManyTicketsException,
            is ItemsFromDifferentEventsException,
            is DuplicateSectorException,
            is UnknownLotsException,
            is LotNotOnSaleException,
            is IdempotencyKeyReusedException -> HttpStatus.UNPROCESSABLE_CONTENT
            is OrderTransitionNotAllowedException,
            is PaymentTooLateException,
            is ConcurrentOrderUpdateException,
            is DuplicateIdempotencyKeyException -> HttpStatus.CONFLICT
        }
        log.warn("Request rejected: {} {} -> {} {}: {}", request.method, request.requestURI, status.value(), ex.javaClass.simpleName, ex.message)
        return error(status, ex.message.orEmpty(), request)
    }

    /**
     * The stock lock was not acquired in time while reserving (ADR 0004): the lot is too disputed right now.
     * Moved here from the deleted InventoryExceptionHandler, because POST /orders is now what reserves.
     * 503 with Retry-After, so the client tries again shortly.
     */
    @ExceptionHandler(CannotAcquireLockException::class)
    fun handleLockTimeout(ex: CannotAcquireLockException, request: HttpServletRequest): ResponseEntity<ErrorResponseDTO> {
        log.warn("Request rejected: {} {} -> 503 lock timeout: {}", request.method, request.requestURI, ex.mostSpecificCause.message)
        val response = error(HttpStatus.SERVICE_UNAVAILABLE, "Too many people are buying these tickets right now. Try again in a moment.", request)
        return ResponseEntity.status(response.statusCode)
            .header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS.toString())
            .body(response.body)
    }

    companion object {
        private val log = LoggerFactory.getLogger(OrderExceptionHandler::class.java)

        /** The lock waits up to 3 s (ADR 0004); a disputed lot usually frees up within a second. */
        private const val RETRY_AFTER_SECONDS = 1
    }
}
