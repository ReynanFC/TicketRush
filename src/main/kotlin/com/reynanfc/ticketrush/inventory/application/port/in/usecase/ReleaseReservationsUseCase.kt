package com.reynanfc.ticketrush.inventory.application.port.`in`.usecase

import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ReleaseReservationsCommand

interface ReleaseReservationsUseCase {

    /**
     * @throws com.reynanfc.ticketrush.inventory.domain.exception.InvalidReservationTransitionException
     * if a reservation is CONFIRMED (sold tickets are never given back)
     * @throws IllegalStateException if the order has no reservations
     */
    fun release(command: ReleaseReservationsCommand)
}
