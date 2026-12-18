package com.reynanfc.ticketrush.shared.messaging.relay

import java.util.UUID

/**
 * A message ready to go to the broker: an outbox row without its bookkeeping (status, attempts).
 *
 * @property id the envelope's messageId, also used to match the broker's confirm to this message.
 * @property exchange where to publish.
 * @property routingKey how the exchange routes it to queues.
 * @property payload the whole envelope as JSON, published as is.
 */
data class OutgoingMessage(
    val id: UUID,
    val exchange: String,
    val routingKey: String,
    val payload: String,
)
