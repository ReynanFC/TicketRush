package com.reynanfc.ticketrush.inventory.application.service

import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ReleaseReservationsCommand
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ReleaseReservationsUseCase
import com.reynanfc.ticketrush.inventory.application.port.out.LotStockRepository
import com.reynanfc.ticketrush.inventory.application.port.out.ReservationRepository
import com.reynanfc.ticketrush.inventory.domain.enums.ReservationStatus
import com.reynanfc.ticketrush.inventory.domain.exception.LotStockNotFoundException
import org.slf4j.LoggerFactory

/**
 * Gives the tickets held by an order back to the stock of each lot.
 *
 * Lock order, always the same to avoid deadlocks: first the order's reservations, then each lot's stock in
 * lotId order (ADR 0005). findByOrderIdForUpdate already returns the reservations sorted by lotId.
 */
class ReleaseReservationsService(
    private val reservationRepository: ReservationRepository,
    private val lotStockRepository: LotStockRepository,
) : ReleaseReservationsUseCase {

    override fun release(command: ReleaseReservationsCommand) {
        log.debug("Releasing reservations: orderId={}", command.orderId)

        val reservations = reservationRepository.findByOrderIdForUpdate(command.orderId)
        check(reservations.isNotEmpty()) {
            "No reservations found for orderId=${command.orderId}"
        }

        // Only a PENDING reservation gives tickets back; an EXPIRED or RELEASED one was already given back.
        val releasedCount = reservations.count { it.status == ReservationStatus.PENDING }

        val updatedStocks = reservations.map { reservation ->
            val lotStock = lotStockRepository.findByLotIdForReservation(reservation.lotId)
                ?: throw LotStockNotFoundException(reservation.lotId)

            lotStock.release(reservation)
            lotStock
        }

        reservationRepository.saveAll(reservations)
        updatedStocks.forEach(lotStockRepository::save)

        log.info(
            "Reservations released: orderId={}, released={}, alreadyGivenBack={}",
            command.orderId,
            releasedCount,
            reservations.size - releasedCount,
        )
    }

    companion object {
        private val log = LoggerFactory.getLogger(ReleaseReservationsService::class.java)
    }
}
