package com.reynanfc.ticketrush.inventory.application.port.`in`.usecase

import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ConfirmReservationsCommand

interface ConfirmReservationsUseCase {

    /**
     * @throws com.reynanfc.ticketrush.inventory.domain.exception.InvalidReservationTransitionException
     * if a reservation is EXPIRED or RELEASED
     * @throws IllegalStateException if the order has no reservations
     */
    fun confirm(command: ConfirmReservationsCommand)
}
