package com.reynanfc.ticketrush.order.adapter.`in`.event

import com.reynanfc.ticketrush.inventory.api.event.ReservationsExpired
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.ExpireOrderUseCase
import com.reynanfc.ticketrush.order.domain.exception.ConcurrentOrderUpdateException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

/**
 * Input adapter: like a controller, but the "request" is the inventory's integration event.
 *
 * AFTER_COMMIT (unlike the inventory's `CatalogEventPublishedListener`): it runs only if the expiration was committed,
 * and in a separate step, closer to how two services will talk in step 6.
 *
 * Trade-off: if the application stops between the inventory's commit and this listener, the event is lost and the
 * order stays AwaitingPayment while its tickets are back on sale. The outbox in step 5 fixes exactly that.
 * An exception thrown here does not undo the expiration either: Spring only logs it.
 *
 * #37: if the buyer cancelled or paid while the sweep committed, the first attempt loses on the order's version
 * (ConcurrentOrderUpdateException). Retry it **once**, here and not in the service: the failed transaction is already
 * rollback-only, and the use case's bean opens a new one per call. In step 6 this is RabbitMQ's redelivery.
 */
@Component
class ReservationsExpiredListener(
    private val expireOrderUseCase: ExpireOrderUseCase,
) {

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun on(event: ReservationsExpired) {
        try {
            expireOrderUseCase.expire(event.orderId)
        } catch (e: ConcurrentOrderUpdateException) {
            // Lost to a buyer's command: read the order again; the state machine will most likely ignore the event.
            log.debug("Expiration lost a race, retrying once: orderId={}", event.orderId)
            expireOrderUseCase.expire(event.orderId)
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(ReservationsExpiredListener::class.java)
    }
}
