package com.reynanfc.ticketrush.inventory.adapter.`in`.web.mapper

import com.reynanfc.ticketrush.inventory.adapter.`in`.web.dto.request.ReserveTicketsRequestDTO
import com.reynanfc.ticketrush.inventory.adapter.`in`.web.dto.response.ReservationResponseDTO
import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ReserveTicketsCommand
import com.reynanfc.ticketrush.inventory.domain.model.Reservation

// Translates between the API's shape and the core: request DTO -> command on the way in, domain -> response DTO on the way out.
object ReservationWebMapper {

    fun toCommand(request: ReserveTicketsRequestDTO) = ReserveTicketsCommand(
        orderId = request.orderId,
        items = request.items.map { ReserveTicketsCommand.Item(lotId = it.lotId, quantity = it.quantity) },
    )

    fun toResponse(reservation: Reservation) = ReservationResponseDTO(
        id = reservation.id,
        orderId = reservation.orderId,
        lotId = reservation.lotId,
        quantity = reservation.quantity,
        status = reservation.status.name,
        expiresAt = reservation.expiresAt,
    )
}
