package com.reynanfc.ticketrush.order.adapter.out.persistence.entity

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.util.UUID

/**
 * Database shape of the `orders` table (V4). No business rules here: they live in domain.model.Order.
 *
 * @property status the state as text, written and read by OrderPersistenceMapper. A plain String, not
 * `@Enumerated`: OrderState is a sealed interface, not an enum.
 * @property items the rows of `order_items`. The items are values without an identity of their own, so they are
 * an `@ElementCollection`, not a `@OneToMany` of entities like the catalog's sectors: they live and die with the order.
 * @property version optimistic lock of the order. Null means a new order: Spring Data then persists it
 * without a SELECT first (#5).
 */
@Entity
@Table(name = "orders")
class OrderEntity(
    @Id
    var id: UUID,

    @Column(name = "idempotency_key", nullable = false)
    var idempotencyKey: UUID,

    @Column(name = "user_id", nullable = false)
    var userId: UUID,

    @Column(name = "event_id", nullable = false)
    var eventId: UUID,

    @Column(nullable = false, length = 20)
    var status: String,

    @ElementCollection
    @CollectionTable(name = "order_items", joinColumns = [JoinColumn(name = "order_id")])
    var items: MutableList<OrderItemEmbeddable> = mutableListOf(),

    @Version
    var version: Long? = null,
)
