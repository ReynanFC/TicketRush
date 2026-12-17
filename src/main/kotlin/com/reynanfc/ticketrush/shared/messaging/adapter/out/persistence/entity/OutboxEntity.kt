package com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.util.UUID

/**
 * Database shape of the outbox table (V7, ADR 0007). Not a domain object: the outbox is infrastructure, so there is
 * no mapper, only this entity.
 *
 * @property id the envelope's messageId: one row per message, and the consumer dedupes by the same id (#60).
 * @property aggregateType the kind of aggregate that produced the message, such as `order`.
 * @property aggregateId the id of that aggregate, as text so any id type fits.
 * @property exchange the RabbitMQ exchange the relay publishes to.
 * @property routingKey the routing key the relay publishes with.
 * @property payload the whole envelope serialized as JSON, published as is by the relay. `@JdbcTypeCode(JSON)`
 *   makes Hibernate bind the String as `jsonb` instead of `varchar`, which Postgres would reject.
 * @property status see [OutboxStatus]; a new row is always [OutboxStatus.PENDING].
 * @property attempts how many times the relay tried to publish it.
 * @property createdAt when the message occurred (the envelope's occurredAt).
 * @property sentAt when the broker confirmed it; null until then.
 */
@Entity
@Table(name = "outbox")
class OutboxEntity(
    @Id
    var id: UUID,

    @Column(name = "aggregate_type", nullable = false)
    var aggregateType: String,

    @Column(name = "aggregate_id", nullable = false)
    var aggregateId: String,

    @Column(nullable = false)
    var exchange: String,

    @Column(name = "routing_key", nullable = false)
    var routingKey: String,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    var payload: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var status: OutboxStatus = OutboxStatus.PENDING,

    @Column(nullable = false)
    var attempts: Int = 0,

    @Column(name = "created_at", nullable = false)
    var createdAt: Instant,

    @Column(name = "sent_at")
    var sentAt: Instant? = null,
)
