package com.reynanfc.ticketrush.shared.adapter.`in`.web.exception

import com.reynanfc.ticketrush.shared.adapter.`in`.web.dto.error.ErrorResponseDTO
import com.reynanfc.ticketrush.shared.adapter.`in`.web.dto.error.FieldErrorDTO
import com.reynanfc.ticketrush.shared.adapter.`in`.web.dto.error.ValidationErrorResponseDTO
import com.reynanfc.ticketrush.shared.adapter.`in`.web.exception.ErrorResponses.error
import com.reynanfc.ticketrush.shared.adapter.`in`.web.exception.ErrorResponses.validationError
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.ErrorResponse
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import tools.jackson.core.JacksonException

// Errors that mean the same thing in every module: invalid input and unexpected failures.
// Each module has its own advice for its business errors (CatalogExceptionHandler, OrderExceptionHandler).
// Spring asks the advices in @Order and uses the first one that has a handler for the exception. This one has the
// catch-all for Exception, so it must be asked last: otherwise it would answer 500 before the module's advice runs.
@Order(Ordered.LOWEST_PRECEDENCE)
@RestControllerAdvice
class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleInvalidBody(
        ex: MethodArgumentNotValidException,
        request: HttpServletRequest,
    ): ResponseEntity<ValidationErrorResponseDTO> {
        val fieldErrors = ex.bindingResult.fieldErrors
            .map { FieldErrorDTO(it.field, it.defaultMessage ?: "is invalid", it.rejectedValue) }
            .sortedBy { it.field }
        log.debug("Invalid body: {} {} -> {}", request.method, request.requestURI, fieldErrors.map { it.field })
        return validationError(fieldErrors, request)
    }

    // JSON could not be read: malformed, a required field is missing or a value has the wrong type
    // (e.g. "abc" in a UUID). This happens before @Valid runs.
    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleUnreadableBody(
        ex: HttpMessageNotReadableException,
        request: HttpServletRequest,
    ): ResponseEntity<*> {
        val field = (ex.cause as? JacksonException)?.path
            ?.mapNotNull { it.propertyName }
            ?.joinToString(".")
            ?.takeIf { it.isNotEmpty() }
            ?: return error(HttpStatus.BAD_REQUEST, "Malformed JSON", request)

        val fieldError = FieldErrorDTO(field, "is missing or has an invalid format", rejectedValue = null)
        return validationError(listOf(fieldError), request)
    }

    // A path variable or a header has the wrong type, e.g. /events/abc or "Idempotency-Key: abc" instead of a UUID.
    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun handleTypeMismatch(
        ex: MethodArgumentTypeMismatchException,
        request: HttpServletRequest,
    ): ResponseEntity<ValidationErrorResponseDTO> {
        val expected = ex.requiredType?.simpleName ?: "a valid value"
        val fieldError = FieldErrorDTO(ex.name, "must be a valid $expected", ex.value)
        return validationError(listOf(fieldError), request)
    }

    // Input rules checked by require(...) in the domain or in a command, e.g. a lot whose endsAt is not after startsAt.
    @ExceptionHandler(IllegalArgumentException::class)
    fun handleIllegalArgument(ex: IllegalArgumentException, request: HttpServletRequest): ResponseEntity<ErrorResponseDTO> {
        log.warn("Request rejected: {} {} -> 400: {}", request.method, request.requestURI, ex.message)
        return error(HttpStatus.BAD_REQUEST, ex.message ?: "Invalid request", request)
    }

    // Anything else. Spring's own errors (405 wrong method, 415 wrong Content-Type...) implement ErrorResponse
    // and keep their status. The rest is a bug: the real cause goes to the log, never to the client.
    @ExceptionHandler(Exception::class)
    fun handleUnexpected(ex: Exception, request: HttpServletRequest): ResponseEntity<ErrorResponseDTO> {
        if (ex is ErrorResponse) {
            val status = HttpStatus.valueOf(ex.statusCode.value())
            return error(status, ex.body.detail ?: status.reasonPhrase, request)
        }
        log.error("Unexpected error on {} {}", request.method, request.requestURI, ex)
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error. Try again later.", request)
    }

    companion object {
        private val log = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)
    }
}
