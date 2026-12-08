package com.reynanfc.ticketrush.order.domain.exception

import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import com.reynanfc.ticketrush.order.domain.state.OrderState
import java.util.UUID

/**
 * A buyer command (pay, cancel) arrived in a state that ignores it, such as paying a Cancelled order.
 *
 * Only for commands: for an asynchronous message (a late or repeated ReservationsExpired, #36), an ignored
 * event is normal and is just logged (see [com.reynanfc.ticketrush.order.domain.state.Transition.ignored]).
 */
class OrderTransitionNotAllowedException(
    val orderId: UUID,
    val state: OrderState,
    val event: OrderEvent,
) : OrderException("Order $orderId is $state and does not accept $event")
