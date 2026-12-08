package com.reynanfc.ticketrush.order.adapter.`in`.event

import com.reynanfc.ticketrush.inventory.api.event.ReservationsExpired
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.ExpireOrderUseCase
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
 */
@Component
class ReservationsExpiredListener(
    private val expireOrderUseCase: ExpireOrderUseCase,
) {

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun on(event: ReservationsExpired) {
        expireOrderUseCase.expire(event.orderId)
    }
}
