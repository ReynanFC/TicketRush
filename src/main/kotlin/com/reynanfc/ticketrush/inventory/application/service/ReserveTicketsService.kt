package com.reynanfc.ticketrush.inventory.application.service

import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ReserveTicketsCommand
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ReserveTicketsUseCase
import com.reynanfc.ticketrush.inventory.application.port.out.LotStockRepository
import com.reynanfc.ticketrush.inventory.application.port.out.ReservationRepository
import com.reynanfc.ticketrush.inventory.domain.exception.LotStockNotFoundException
import com.reynanfc.ticketrush.inventory.domain.model.Reservation
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Duration
import java.time.Instant

// Read-modify-write made safe by a pessimistic lock: findByLotIdForReservation locks the stock row
// until the transaction ends, so concurrent reservations for the same lot run one at a time (#15, #16).
class ReserveTicketsService(
    private val lotStockRepository: LotStockRepository,
    private val reservationRepository: ReservationRepository,
    private val clock: Clock,
) : ReserveTicketsUseCase {

    override fun reserve(command: ReserveTicketsCommand): List<Reservation> {
        log.debug("Reserving tickets: orderId={}, items={}", command.orderId, command.items)

        val expiresAt = Instant.now(clock).plus(RESERVATION_TTL)

        // Two phases: lock and reserve every lot in memory first, save only when all of them succeeded.
        // Locks are taken in lotId order, so two orders with the same lots never wait on each other (deadlock).
        val reserved = command.items
            .sortedBy { it.lotId }
            .map { item ->
                val lotStock = lotStockRepository.findByLotIdForReservation(item.lotId)
                    ?: throw LotStockNotFoundException(item.lotId)

                val reservation = lotStock.reserve(command.orderId, item.quantity, expiresAt)
                lotStock to reservation
            }

        reserved.forEach { (lotStock, reservation) ->
            lotStockRepository.save(lotStock)
            reservationRepository.save(reservation)
            log.info(
                "Tickets reserved: reservationId={}, orderId={}, lotId={}, quantity={}, available={}, expiresAt={}",
                reservation.id, reservation.orderId, reservation.lotId, reservation.quantity, lotStock.available,
                reservation.expiresAt,
            )
        }

        return reserved.map { (_, reservation) -> reservation }
    }

    companion object {
        // How long the tickets stay held while the order is paid (roadmap step 4 expires them).
        val RESERVATION_TTL: Duration = Duration.ofMinutes(10)

        private val log = LoggerFactory.getLogger(ReserveTicketsService::class.java)
    }
}
