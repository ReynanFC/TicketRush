package com.reynanfc.ticketrush.inventory.application.service

import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ConfirmReservationsCommand
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ConfirmReservationsUseCase
import com.reynanfc.ticketrush.inventory.application.port.out.ReservationRepository
import org.slf4j.LoggerFactory

/**
 * Turns the reservations of an order into sold tickets. The stock does not change: the tickets already left it
 * when they were reserved.
 *
 * The reservations are read with a lock, so a confirmation and the expiration of the same order (#36) run one
 * at a time: whoever locks first wins, and the other sees the new status (ADR 0006).
 */
class ConfirmReservationsService(
    private val reservationRepository: ReservationRepository,
) : ConfirmReservationsUseCase {

    override fun confirm(command: ConfirmReservationsCommand) {
        log.debug("Confirming reservations: orderId={}", command.orderId)

        val reservations = reservationRepository.findByOrderIdForUpdate(command.orderId)
        check(reservations.isNotEmpty()) {
            "No reservations found for orderId=${command.orderId}"
        }

        reservations.forEach { reservation ->
            reservation.confirm()
        }

        reservationRepository.saveAll(reservations)

        log.info("Reservations confirmed: orderId={}, count={}", command.orderId, reservations.size)
    }

    companion object {
        private val log = LoggerFactory.getLogger(ConfirmReservationsService::class.java)
    }
}
