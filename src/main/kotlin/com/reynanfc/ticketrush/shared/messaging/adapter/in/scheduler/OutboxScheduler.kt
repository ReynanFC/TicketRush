package com.reynanfc.ticketrush.shared.messaging.adapter.`in`.scheduler

import com.reynanfc.ticketrush.shared.messaging.relay.OutboxCleanup
import com.reynanfc.ticketrush.shared.messaging.relay.OutboxRelay
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Input adapter driven by the clock, like ReservationExpirationScheduler: it only calls the relay and the cleanup.
 *
 * `fixedDelay`: the next run starts a full delay after the previous one ended, so a slow broker never makes runs
 * pile up. Turned off with `ticketrush.outbox.relay.enabled=false`, so tests run the relay by hand.
 */
@Component
@ConditionalOnProperty(name = ["ticketrush.outbox.relay.enabled"], havingValue = "true", matchIfMissing = true)
class OutboxScheduler(
    private val outboxRelay: OutboxRelay,
    private val outboxCleanup: OutboxCleanup,
) {

    @Scheduled(fixedDelayString = "\${ticketrush.outbox.relay.delay:PT0.5S}")
    fun relay() {
        outboxRelay.publishPending()
    }

    /** Once a day at 04:00 UTC, when the sales are quiet. */
    @Scheduled(cron = "0 0 4 * * *", zone = "UTC")
    fun cleanUp() {
        outboxCleanup.purge()
    }
}
