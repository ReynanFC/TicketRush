package com.reynanfc.ticketrush.shared.messaging

import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/** Unit tests of [MessageEnvelope.create]: the ids that tie the messages of one flow together. */
class MessageEnvelopeTest {

    private val occurredAt = Instant.parse("2026-12-16T12:00:00Z")
    private val payload = SamplePayload(orderId = UUID.fromString("00000000-0000-0000-0000-000000000001"))

    private fun create(causedBy: MessageEnvelope<*>? = null) = MessageEnvelope.create(
        type = "inventory.reservations-expired.v1",
        version = 1,
        producer = "inventory",
        payload = payload,
        occurredAt = occurredAt,
        causedBy = causedBy,
    )

    @Test
    fun `should copy the given fields`() {
        val envelope = create()

        assertEquals("inventory.reservations-expired.v1", envelope.type)
        assertEquals(1, envelope.version)
        assertEquals("inventory", envelope.producer)
        assertEquals(payload, envelope.payload)
        assertEquals(occurredAt, envelope.occurredAt)
    }

    @Test
    fun `should give every message its own id`() {
        assertNotEquals(create().messageId, create().messageId)
    }

    @Test
    fun `should start a new flow when nothing caused it`() {
        val envelope = create()

        assertEquals(envelope.messageId, envelope.correlationId)
        assertNull(envelope.causationId)
    }

    @Test
    fun `should join the flow of the message that caused it`() {
        val first = create()
        val second = create(causedBy = first)
        val third = create(causedBy = second)

        assertEquals(first.correlationId, second.correlationId)
        assertEquals(first.correlationId, third.correlationId)
        assertEquals(first.messageId, second.causationId)
        assertEquals(second.messageId, third.causationId)
    }

    @Test
    fun `should reject a type whose version does not match`() {
        assertFailsWith<IllegalArgumentException> {
            MessageEnvelope.create(
                type = "inventory.reservations-expired.v1",
                version = 2,
                producer = "inventory",
                payload = payload,
                occurredAt = occurredAt,
            )
        }
    }

    @Test
    fun `should reject a type without a version`() {
        assertFailsWith<IllegalArgumentException> {
            MessageEnvelope.create(
                type = "inventory.reservations-expired",
                version = 1,
                producer = "inventory",
                payload = payload,
                occurredAt = occurredAt,
            )
        }
    }
}

/** A stand-in event for the tests of this package. */
data class SamplePayload(val orderId: UUID)
