package com.reynanfc.ticketrush.shared.messaging.relay

import java.util.UUID

/**
 * Output port of the relay: hands messages to the broker. Splitting it from [OutboxRelay] keeps the relay's
 * bookkeeping (SENT, attempts, FAILED) testable without RabbitMQ, and the RabbitMQ details out of the relay.
 */
fun interface MessagePublisher {

    /**
     * Publishes the batch and waits for the broker's answer.
     *
     * Never throws because of the broker: a message that could not be published, was not confirmed in time, was
     * refused (nack) or could not be routed to any queue (returned) is simply left out of the result.
     *
     * @return the ids of the messages the broker confirmed and routed. Only these may become SENT.
     */
    fun publish(messages: List<OutgoingMessage>): Set<UUID>
}
