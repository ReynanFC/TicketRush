package com.reynanfc.ticketrush.inventory.adapter.`in`.web.exception

import com.reynanfc.ticketrush.inventory.adapter.`in`.web.ReservationController
import com.reynanfc.ticketrush.inventory.domain.exception.InsufficientStockException
import com.reynanfc.ticketrush.inventory.domain.exception.InvalidReservationTransitionException
import com.reynanfc.ticketrush.inventory.domain.exception.InventoryException
import com.reynanfc.ticketrush.inventory.domain.exception.LotStockNotFoundException
import com.reynanfc.ticketrush.shared.adapter.`in`.web.dto.error.ErrorResponseDTO
import com.reynanfc.ticketrush.shared.adapter.`in`.web.exception.ErrorResponses.error
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.dao.CannotAcquireLockException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

// Business errors of the inventory. Only for the controllers in the inventory's web package (basePackageClasses),
// and asked before GlobalExceptionHandler (@Order), which handles invalid input and unexpected errors.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackageClasses = [ReservationController::class])
class InventoryExceptionHandler {

    // InventoryException is sealed, so this when is exhaustive:
    // a new exception in the domain does not compile until it gets a status here.
    @ExceptionHandler(InventoryException::class)
    fun handleInventory(ex: InventoryException, request: HttpServletRequest): ResponseEntity<ErrorResponseDTO> {
        val status = when (ex) {
            is LotStockNotFoundException -> HttpStatus.NOT_FOUND
            is InsufficientStockException,
            is InvalidReservationTransitionException -> HttpStatus.CONFLICT
        }
        log.warn("Request rejected: {} {} -> {} {}: {}", request.method, request.requestURI, status.value(), ex.javaClass.simpleName, ex.message)
        return error(status, ex.message.orEmpty(), request)
    }

    // UNIQUE (order_id, lot_id), the last layer of defense (ADR 0005): the same order sent again.
    // The cause has SQL and constraint names, so it goes to the log only.
    @ExceptionHandler(DataIntegrityViolationException::class)
    fun handleDuplicateReservation(ex: DataIntegrityViolationException, request: HttpServletRequest): ResponseEntity<ErrorResponseDTO> {
        log.warn("Request rejected: {} {} -> 409 duplicate reservation: {}", request.method, request.requestURI, ex.mostSpecificCause.message)
        return error(HttpStatus.CONFLICT, "This order already has a reservation for one of the lots.", request)
    }

    // The stock lock was not acquired in time (ADR 0004): the lot is too disputed right now, the client can try again.
    @ExceptionHandler(CannotAcquireLockException::class)
    fun handleLockTimeout(ex: CannotAcquireLockException, request: HttpServletRequest): ResponseEntity<ErrorResponseDTO> {
        log.warn("Request rejected: {} {} -> 503 lock timeout: {}", request.method, request.requestURI, ex.mostSpecificCause.message)
        val response = error(HttpStatus.SERVICE_UNAVAILABLE, "Too many people are buying these tickets right now. Try again in a moment.", request)
        return ResponseEntity.status(response.statusCode)
            .header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS.toString())
            .body(response.body)
    }

    companion object {
        private val log = LoggerFactory.getLogger(InventoryExceptionHandler::class.java)

        // The lock waits up to 3 s (ADR 0004); a disputed lot usually frees up within a second.
        private const val RETRY_AFTER_SECONDS = 1
    }
}
