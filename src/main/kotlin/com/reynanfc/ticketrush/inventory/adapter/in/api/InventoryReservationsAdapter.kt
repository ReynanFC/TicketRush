package com.reynanfc.ticketrush.inventory.adapter.`in`.api

import com.reynanfc.ticketrush.inventory.api.InventoryReservations
import com.reynanfc.ticketrush.inventory.api.ReservationsNotConfirmableException
import com.reynanfc.ticketrush.inventory.api.ReservationsNotReleasableException
import com.reynanfc.ticketrush.inventory.api.StockUnavailableException
import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ConfirmReservationsCommand
import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ReleaseReservationsCommand
import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ReserveTicketsCommand
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ConfirmReservationsUseCase
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ReleaseReservationsUseCase
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ReserveTicketsUseCase
import com.reynanfc.ticketrush.inventory.domain.exception.InsufficientStockException
import com.reynanfc.ticketrush.inventory.domain.exception.InvalidReservationTransitionException
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Input adapter: like a controller, but the caller is another module in the same process.
 *
 * It only translates: the public [InventoryReservations] calls become commands for the use cases, and the
 * internal exceptions the caller must react to become the public ones of `inventory.api`.
 * The use cases run in TransactionTemplate with propagation REQUIRED, so they join the caller's transaction.
 */
@Component
class InventoryReservationsAdapter(
    private val reserveTickets: ReserveTicketsUseCase,
    private val confirmReservations: ConfirmReservationsUseCase,
    private val releaseReservations: ReleaseReservationsUseCase,
) : InventoryReservations {

    override fun reserve(orderId: UUID, items: List<InventoryReservations.Item>) {
        val command = ReserveTicketsCommand(
            orderId = orderId,
            items = items.map { ReserveTicketsCommand.Item(lotId = it.lotId, quantity = it.quantity) },
        )

        try {
            reserveTickets.reserve(command)
        } catch (e: InsufficientStockException) {
            throw StockUnavailableException(e.lotId, e.requested, e.available, e)
        }
    }

    override fun confirm(orderId: UUID) {
        try {
            confirmReservations.confirm(ConfirmReservationsCommand(orderId))
        } catch (e: InvalidReservationTransitionException) {
            throw ReservationsNotConfirmableException(orderId, e)
        }
    }

    override fun release(orderId: UUID) {
        try {
            releaseReservations.release(ReleaseReservationsCommand(orderId))
        } catch (e: InvalidReservationTransitionException) {
            throw ReservationsNotReleasableException(orderId, e)
        }
    }
}
