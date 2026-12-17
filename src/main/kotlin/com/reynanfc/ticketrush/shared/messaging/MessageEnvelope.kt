package com.reynanfc.ticketrush.shared.messaging

import java.time.Instant
import java.util.UUID

/**
 * What travels on the broker: the event ([payload]) plus the metadata every consumer needs (MODELAGEM.md, section 7.1).
 *
 * @property messageId unique per message. The outbox row id and the consumer's dedupe key (#60).
 * @property type what the message means, with its version, such as `inventory.reservations-expired.v1`. Consumers
 *   route on it. The version is in the name because in step 6 each service deploys alone, so a producer may already
 *   send `v2` while a consumer still reads `v1`.
 * @property version the same version as a number, so a consumer can compare it without parsing [type].
 * @property occurredAt when the event happened, in UTC.
 * @property correlationId shared by every message of one flow (a purchase, an expiration). Lets the logs of all
 *   services be joined. The first message of a flow uses its own [messageId].
 * @property causationId the [messageId] of the message that caused this one; null for the first message of a flow.
 * @property producer the module (later, the service) that wrote it, such as `inventory`.
 * @property payload the event itself.
 */
data class MessageEnvelope<T>(
    val messageId: UUID,
    val type: String,
    val version: Int,
    val occurredAt: Instant,
    val correlationId: UUID,
    val causationId: UUID?,
    val producer: String,
    val payload: T,
) {

    companion object {

        /**
         * Creates the envelope of a new message.
         *
         * @param causedBy the message being handled when this one is created, if any. The new message joins its
         *   flow (same correlationId) and points back to it (causationId).
         * @throws IllegalArgumentException if [type] does not end with `.v` + [version].
         */
        fun <T> create(
            type: String,
            version: Int,
            producer: String,
            payload: T,
            occurredAt: Instant,
            causedBy: MessageEnvelope<*>? = null,
        ): MessageEnvelope<T> {

            require(type.endsWith(".v$version")) {
                "Message type '$type' must end with '.v$version'"
            }

            val messageId = UUID.randomUUID()

            return MessageEnvelope(
                messageId = messageId,
                type = type,
                version = version,
                occurredAt = occurredAt,
                correlationId = causedBy?.correlationId ?: messageId,
                causationId = causedBy?.messageId,
                producer = producer,
                payload = payload,
            )
        }
    }
}