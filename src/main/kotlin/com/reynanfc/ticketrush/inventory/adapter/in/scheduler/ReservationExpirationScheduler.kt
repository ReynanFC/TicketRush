package com.reynanfc.ticketrush.inventory.adapter.`in`.scheduler

import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ExpireDueReservationsUseCase
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Input adapter: like a controller, but the "request" is the clock. Only calls the use case.
 *
 * `fixedDelay`, not `fixedRate`: the next sweep starts a full delay after the previous one ended, so sweeps never
 * pile up. Expiration is not exact: a reservation expires between `expiresAt` and `expiresAt` + the delay (ADR 0006).
 *
 * Turned off with `ticketrush.inventory.expiration.enabled=false`, so integration tests can run a sweep by hand
 * without a background one racing them. In step 5 or 6 a queue with TTL replaces it; the use case stays.
 */
@Component
@ConditionalOnProperty(name = ["ticketrush.inventory.expiration.enabled"], havingValue = "true", matchIfMissing = true)
class ReservationExpirationScheduler(
    private val expireDueReservationsUseCase: ExpireDueReservationsUseCase,
) {

    @Scheduled(fixedDelayString = "\${ticketrush.inventory.expiration.sweep-delay:PT30S}")
    fun sweep() {
        expireDueReservationsUseCase.expireDue()
    }
}
