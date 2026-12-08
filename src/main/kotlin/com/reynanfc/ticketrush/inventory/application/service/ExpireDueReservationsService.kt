package com.reynanfc.ticketrush.inventory.application.service

import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ExpireDueReservationsUseCase
import com.reynanfc.ticketrush.inventory.application.port.out.LotStockRepository
import com.reynanfc.ticketrush.inventory.application.port.out.ReservationRepository
import com.reynanfc.ticketrush.inventory.application.port.out.ReservationsExpiredNotifier
import com.reynanfc.ticketrush.inventory.domain.exception.LotStockNotFoundException
import com.reynanfc.ticketrush.inventory.domain.model.LotStock
import com.reynanfc.ticketrush.inventory.domain.model.Reservation
import org.slf4j.LoggerFactory
import java.time.Clock
import java.util.UUID

/**
 * The inventory owns the clock (ADR 0006, section 3): it finds the due reservations, expires them, gives the tickets
 * back and only then tells the order.
 *
 * Lock order, the same as [ReleaseReservationsService] to avoid deadlocks: first the reservations, then each lot's
 * stock in lotId order (ADR 0005). Unlike release, a sweep holds reservations of many orders and many lots.
 *
 * Runs inside one transaction opened by the bean (see InventoryConfiguration).
 *
 * @property batchSize the most reservations one sweep handles, so a backlog never becomes one huge transaction
 */
class ExpireDueReservationsService(
    private val reservationRepository: ReservationRepository,
    private val lotStockRepository: LotStockRepository,
    private val reservationsExpiredNotifier: ReservationsExpiredNotifier,
    private val clock: Clock,
    private val batchSize: Int,
) : ExpireDueReservationsUseCase {

    override fun expireDue(): Int {
        val now = clock.instant()
        log.debug("Sweeping due reservations: now={}, batchSize={}", now, batchSize)

        val dueReservations = reservationRepository.findDueForUpdate(now = now, limit = batchSize)
        if (dueReservations.isEmpty()) return 0

        val stocksByLotId = lockStocksInLotOrder(dueReservations)
        dueReservations.forEach { reservation -> stocksByLotId.getValue(reservation.lotId).expire(reservation) }

        reservationRepository.saveAll(dueReservations)
        stocksByLotId.values.forEach(lotStockRepository::save)

        // After the saves, but still inside the transaction: the order's listener only runs once it commits.
        val orderIds = dueReservations.map { it.orderId }.distinct()
        orderIds.forEach(reservationsExpiredNotifier::notifyExpired)

        log.info(
            "Reservations expired: reservations={}, orders={}, lots={}",
            dueReservations.size, orderIds.size, stocksByLotId.size,
        )

        return dueReservations.size
    }

    /**
     * Locks the stock of every lot in [reservations] once, in lotId order (ADR 0005): several reservations of the same
     * lot share one lock, and the fixed order avoids a deadlock with a reserve or release running at the same time.
     *
     * @throws LotStockNotFoundException if a reservation points to a lot without stock
     */
    private fun lockStocksInLotOrder(reservations: List<Reservation>): Map<UUID, LotStock> =
        reservations.map { it.lotId }
            .distinct()
            .sorted()
            .associateWith { lotId ->
                lotStockRepository.findByLotIdForReservation(lotId) ?: throw LotStockNotFoundException(lotId)
            }

    companion object {
        private val log = LoggerFactory.getLogger(ExpireDueReservationsService::class.java)
    }
}
