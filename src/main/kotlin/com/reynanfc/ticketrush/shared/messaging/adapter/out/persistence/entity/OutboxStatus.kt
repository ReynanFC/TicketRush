package com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.entity

/**
 * Lifecycle of an outbox row (MODELAGEM.md, section 7.1).
 *
 * - [PENDING]: written by a use case, not published yet.
 * - [SENT]: the broker confirmed it (publisher confirm, #58).
 * - [FAILED]: the relay gave up after too many attempts (#58).
 */
enum class OutboxStatus {
    PENDING,
    SENT,
    FAILED,
}
