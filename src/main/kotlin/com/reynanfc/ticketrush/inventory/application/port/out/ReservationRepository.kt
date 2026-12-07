package com.reynanfc.ticketrush.inventory.application.port.out

import com.reynanfc.ticketrush.inventory.domain.model.Reservation
import java.util.UUID

interface ReservationRepository {

    fun save(reservation: Reservation)
    fun findById(id: UUID): Reservation?

    /**
     * The reservations of [orderId], sorted by lotId, locked until the transaction ends (SELECT ... FOR UPDATE).
     * Must run inside a transaction: a lock outside one would be released right away.
     */
    fun findByOrderIdForUpdate(orderId: UUID): List<Reservation>

    /** Saves every reservation in [reservations], in one go. Used after changing all of an order's reservations. */
    fun saveAll(reservations: List<Reservation>)
}
