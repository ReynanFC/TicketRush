package com.reynanfc.ticketrush.inventory.application.port.`in`.usecase

interface ExpireDueReservationsUseCase {

    /**
     * One sweep: expires up to one batch of PENDING reservations whose `expiresAt` has passed, gives their tickets
     * back to the stock and notifies each affected order once.
     *
     * @return how many reservations expired in this sweep
     */
    fun expireDue(): Int
}
