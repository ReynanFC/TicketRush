package com.reynanfc.ticketrush.inventory.adapter.`in`.web

import com.reynanfc.ticketrush.inventory.adapter.`in`.web.docs.ReservationControllerDocs
import com.reynanfc.ticketrush.inventory.adapter.`in`.web.dto.request.ReserveTicketsRequestDTO
import com.reynanfc.ticketrush.inventory.adapter.`in`.web.dto.response.ReservationResponseDTO
import com.reynanfc.ticketrush.inventory.adapter.`in`.web.mapper.ReservationWebMapper
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ReserveTicketsUseCase
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

// Temporary input adapter (#17): in the final design the inventory is not exposed to the front, the order calls
// the reservation (MODELAGEM.md, section 2). It exists until step 4, when POST /orders takes its place.
@RestController
@RequestMapping("/reservations")
class ReservationController(
    private val reserveTicketsUseCase: ReserveTicketsUseCase,
) : ReservationControllerDocs {

    // 201 without Location: there is no GET for a reservation yet.
    @PostMapping
    override fun reserve(@Valid @RequestBody request: ReserveTicketsRequestDTO): ResponseEntity<List<ReservationResponseDTO>> {
        val reservations = reserveTicketsUseCase.reserve(ReservationWebMapper.toCommand(request))
        return ResponseEntity.status(HttpStatus.CREATED).body(reservations.map(ReservationWebMapper::toResponse))
    }
}
