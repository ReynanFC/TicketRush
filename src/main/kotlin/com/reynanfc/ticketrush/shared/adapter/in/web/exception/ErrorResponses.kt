package com.reynanfc.ticketrush.shared.adapter.`in`.web.exception

import com.reynanfc.ticketrush.shared.adapter.`in`.web.dto.error.ErrorResponseDTO
import com.reynanfc.ticketrush.shared.adapter.`in`.web.dto.error.FieldErrorDTO
import com.reynanfc.ticketrush.shared.adapter.`in`.web.dto.error.ValidationErrorResponseDTO
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import java.time.Instant

// Builds the error bodies, so every module's handler answers in the same shape.
object ErrorResponses {

    fun error(status: HttpStatus, message: String, request: HttpServletRequest): ResponseEntity<ErrorResponseDTO> =
        ResponseEntity.status(status).body(
            ErrorResponseDTO(
                timestamp = Instant.now(),
                status = status.value(),
                error = status.reasonPhrase,
                message = message,
                path = request.requestURI,
            ),
        )

    fun validationError(fieldErrors: List<FieldErrorDTO>, request: HttpServletRequest): ResponseEntity<ValidationErrorResponseDTO> =
        ResponseEntity.badRequest().body(
            ValidationErrorResponseDTO(
                timestamp = Instant.now(),
                status = HttpStatus.BAD_REQUEST.value(),
                error = HttpStatus.BAD_REQUEST.reasonPhrase,
                message = "One or more fields are invalid",
                path = request.requestURI,
                fieldErrors = fieldErrors,
            ),
        )
}
