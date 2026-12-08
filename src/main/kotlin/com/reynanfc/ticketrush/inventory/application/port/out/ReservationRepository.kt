package com.reynanfc.ticketrush.inventory.application.port.out

import com.reynanfc.ticketrush.inventory.domain.model.Reservation
import java.time.Instant
import java.util.UUID

interface ReservationRepository {

    fun save(reservation: Reservation)
    fun findById(id: UUID): Reservation?

    /**
     * The reservations of [orderId], sorted by lotId, locked until the transaction ends (SELECT ... FOR UPDATE).
     * Must run inside a transaction: a lock outside one would be released right away.
     */
    fun findByOrderIdForUpdate(orderId: UUID): List<Reservation>

    /**
     * Up to [limit] PENDING reservations whose `expiresAt` is at or before [now], oldest first, locked until the
     * transaction ends. Not sorted by lotId: rows are never waited for (see below), so their order cannot deadlock;
     * the caller locks the lots in lotId order. Rows another transaction already holds (an order being paid or cancelled, or another sweep)
     * are **skipped**, not waited for: they are picked up by a later sweep (SELECT ... FOR UPDATE SKIP LOCKED).
     * Must run inside a transaction, like [findByOrderIdForUpdate].
     */
    fun findDueForUpdate(now: Instant, limit: Int): List<Reservation>

    /** Saves every reservation in [reservations], in one go. Used after changing all of an order's reservations. */
    fun saveAll(reservations: List<Reservation>)
}
