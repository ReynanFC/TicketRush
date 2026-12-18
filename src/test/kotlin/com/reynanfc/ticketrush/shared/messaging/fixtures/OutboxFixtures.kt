package com.reynanfc.ticketrush.shared.messaging.fixtures

import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.entity.OutboxEntity
import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.entity.OutboxStatus
import java.time.Instant
import java.util.UUID

/** Outbox rows written straight to the table, so the relay tests do not depend on [com.reynanfc.ticketrush.shared.messaging.OutboxWriter]. */
object OutboxFixtures {

    val NOW: Instant = Instant.parse("2026-12-16T12:00:00Z")

    fun anOutboxRow(
        id: UUID = UUID.randomUUID(),
        status: OutboxStatus = OutboxStatus.PENDING,
        attempts: Int = 0,
        createdAt: Instant = NOW.minusSeconds(60),
        sentAt: Instant? = null,
        exchange: String = "inventory.events",
        routingKey: String = "reservations.expired",
    ) = OutboxEntity(
        id = id,
        aggregateType = "order",
        aggregateId = UUID.randomUUID().toString(),
        exchange = exchange,
        routingKey = routingKey,
        payload = """{"messageId":"$id"}""",
        status = status,
        attempts = attempts,
        createdAt = createdAt,
        sentAt = sentAt,
    )
}
