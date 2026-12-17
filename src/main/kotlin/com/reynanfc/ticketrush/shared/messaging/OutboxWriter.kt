package com.reynanfc.ticketrush.shared.messaging

/**
 * Output port: records a message to be published later by the OutboxRelay (#58), in the caller's transaction
 * (ADR 0007). Writing here is the only way a use case "publishes": it never talks to RabbitMQ.
 *
 * Implementations must fail when no transaction is open. A row written outside the transaction of the data
 * would bring back the dual write the outbox exists to avoid.
 */
interface OutboxWriter {

    /**
     * @param envelope the whole message; its [MessageEnvelope.messageId] becomes the outbox row id.
     * @param aggregateType the kind of aggregate that produced the message, such as `"order"` (for queries and debugging).
     * @param aggregateId the id of that aggregate.
     * @param exchange the RabbitMQ exchange the relay publishes to.
     * @param routingKey the routing key the relay publishes with.
     */
    fun write(
        envelope: MessageEnvelope<*>,
        aggregateType: String,
        aggregateId: String,
        exchange: String,
        routingKey: String,
    )
}
