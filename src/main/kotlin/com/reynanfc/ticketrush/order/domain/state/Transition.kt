package com.reynanfc.ticketrush.order.domain.state

/**
 * Result of [OrderState.on]: defines where the order goes next and what side effects must be executed.
 *
 * @property next The target [OrderState] after processing the event.
 * @property actions The list of [OrderAction] side effects triggered by this transition.
 * @property ignored `true` when the current state did not expect the event. For asynchronous messages
 * (e.g., duplicate or late events), this is typically just logged; for buyer commands (pay, cancel),
 * the use case translates it into an error.
 */
data class Transition(
    val next: OrderState,
    val actions: List<OrderAction> = emptyList(),
    val ignored: Boolean = false,
) {
    companion object {
        /** Creates a transition where the event changes nothing: stays in [state] with no actions. */
        fun ignore(state: OrderState): Transition = Transition(next = state, ignored = true)
    }
}