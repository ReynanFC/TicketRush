package com.reynanfc.ticketrush.inventory.adapter.out.event

import com.reynanfc.ticketrush.inventory.api.event.ReservationsExpired
import com.reynanfc.ticketrush.inventory.application.port.out.ReservationsExpiredNotifier
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Output adapter: hands [ReservationsExpired] to Spring. Plain `@EventListener`s would run right away, in the sweep's
 * transaction; the order's listener uses AFTER_COMMIT, so it runs only once the expiration is committed.
 */
@Component
class SpringReservationsExpiredNotifier(
    private val applicationEventPublisher: ApplicationEventPublisher,
) : ReservationsExpiredNotifier {

    override fun notifyExpired(orderId: UUID) {
        applicationEventPublisher.publishEvent(ReservationsExpired(orderId))
    }
}
