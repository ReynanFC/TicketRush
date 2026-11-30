package com.reynanfc.ticketrush.catalog.adapter.`in`.web.exception

import com.reynanfc.ticketrush.catalog.adapter.`in`.web.EventController
import com.reynanfc.ticketrush.catalog.domain.exception.CatalogException
import com.reynanfc.ticketrush.catalog.domain.exception.DuplicateLotSortOrderException
import com.reynanfc.ticketrush.catalog.domain.exception.DuplicateSectorNameException
import com.reynanfc.ticketrush.catalog.domain.exception.EventHasNoSectorsException
import com.reynanfc.ticketrush.catalog.domain.exception.EventNotFoundException
import com.reynanfc.ticketrush.catalog.domain.exception.EventNotInDraftException
import com.reynanfc.ticketrush.catalog.domain.exception.LotEndsTooLateException
import com.reynanfc.ticketrush.catalog.domain.exception.OverlappingLotWindowException
import com.reynanfc.ticketrush.catalog.domain.exception.SectorHasNoLotsException
import com.reynanfc.ticketrush.catalog.domain.exception.SectorNotFoundException
import com.reynanfc.ticketrush.shared.adapter.`in`.web.dto.error.ErrorResponseDTO
import com.reynanfc.ticketrush.shared.adapter.`in`.web.exception.ErrorResponses.error
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

// Business errors of the catalog. Only for the controllers in the catalog's web package (basePackageClasses),
// and asked before GlobalExceptionHandler (@Order), which handles invalid input and unexpected errors.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackageClasses = [EventController::class])
class CatalogExceptionHandler {

    // CatalogException is sealed, so this when is exhaustive:
    // a new exception in the domain does not compile until it gets a status here.
    @ExceptionHandler(CatalogException::class)
    fun handleCatalog(ex: CatalogException, request: HttpServletRequest): ResponseEntity<ErrorResponseDTO> {
        val status = when (ex) {
            is EventNotFoundException,
            is SectorNotFoundException -> HttpStatus.NOT_FOUND
            is DuplicateSectorNameException,
            is LotEndsTooLateException,
            is DuplicateLotSortOrderException,
            is OverlappingLotWindowException,
            is EventNotInDraftException,
            is EventHasNoSectorsException,
            is SectorHasNoLotsException -> HttpStatus.UNPROCESSABLE_CONTENT
        }
        log.warn("Request rejected: {} {} -> {} {}: {}", request.method, request.requestURI, status.value(), ex.javaClass.simpleName, ex.message)
        return error(status, ex.message.orEmpty(), request)
    }

    // Someone else changed the event between our read and our save (@Version, #18). No retry: the client reloads.
    @ExceptionHandler(OptimisticLockingFailureException::class)
    fun handleConflict(ex: OptimisticLockingFailureException, request: HttpServletRequest): ResponseEntity<ErrorResponseDTO> {
        log.warn("Request rejected: {} {} -> 409 concurrent change: {}", request.method, request.requestURI, ex.message)
        return error(HttpStatus.CONFLICT, "The event was changed by someone else. Reload it and try again.", request)
    }

    companion object {
        private val log = LoggerFactory.getLogger(CatalogExceptionHandler::class.java)
    }
}
