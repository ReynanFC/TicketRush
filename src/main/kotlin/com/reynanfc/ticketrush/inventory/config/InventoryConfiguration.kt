package com.reynanfc.ticketrush.inventory.config

import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ConfirmReservationsCommand
import com.reynanfc.ticketrush.inventory.application.port.`in`.command.ReleaseReservationsCommand
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ConfirmReservationsUseCase
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.CreateLotStocksUseCase
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ExpireDueReservationsUseCase
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ReleaseReservationsUseCase
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ReserveTicketsUseCase
import com.reynanfc.ticketrush.inventory.application.port.out.LotStockRepository
import com.reynanfc.ticketrush.inventory.application.port.out.ReservationRepository
import com.reynanfc.ticketrush.inventory.application.port.out.ReservationsExpiredNotifier
import com.reynanfc.ticketrush.inventory.application.service.ConfirmReservationsService
import com.reynanfc.ticketrush.inventory.application.service.CreateLotStocksService
import com.reynanfc.ticketrush.inventory.application.service.ExpireDueReservationsService
import com.reynanfc.ticketrush.inventory.application.service.ReleaseReservationsService
import com.reynanfc.ticketrush.inventory.application.service.ReserveTicketsService
import org.springframework.context.annotation.Bean
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock

// Wires the inventory use cases into Spring, outside the core, so the services stay free of annotations.
@Configuration
@EnableScheduling
class InventoryConfiguration {

    @Bean
    fun clock(): Clock = Clock.systemUTC()

    @Bean
    fun reserveTicketsService(
        lotStockRepository: LotStockRepository,
        reservationRepository: ReservationRepository,
        clock: Clock,
        transactionTemplate: TransactionTemplate,
    ): ReserveTicketsUseCase {
        val service = ReserveTicketsService(lotStockRepository, reservationRepository, clock)
        return TransactionalReserveTicketsUseCase(service, transactionTemplate)
    }

    // No TransactionTemplate here on purpose: it runs inside the catalog's publish transaction (see the listener).
    @Bean
    fun createLotStocksService(lotStockRepository: LotStockRepository): CreateLotStocksUseCase {
        return CreateLotStocksService(lotStockRepository)
    }

    /**
     * One transaction per call (#33), like CatalogConfiguration. Propagation REQUIRED: when the order calls it
     * through InventoryReservations, it joins the order's transaction instead of opening its own.
     */
    @Bean
    fun confirmReservationsUseCase(
        reservationRepository: ReservationRepository,
        transactionTemplate: TransactionTemplate,
    ): ConfirmReservationsUseCase {
        val service = ConfirmReservationsService(reservationRepository)
        return object : ConfirmReservationsUseCase {
            override fun confirm(command: ConfirmReservationsCommand) {
                transactionTemplate.executeWithoutResult { service.confirm(command) }
            }
        }
    }

    /** Same transaction rule as [confirmReservationsUseCase]. */
    @Bean
    fun releaseReservationsUseCase(
        reservationRepository: ReservationRepository,
        lotStockRepository: LotStockRepository,
        transactionTemplate: TransactionTemplate,
    ): ReleaseReservationsUseCase {
        val service = ReleaseReservationsService(reservationRepository, lotStockRepository)
        return object : ReleaseReservationsUseCase {
            override fun release(command: ReleaseReservationsCommand) {
                transactionTemplate.executeWithoutResult { service.release(command) }
            }
        }
    }

    /**
     * One transaction per sweep (#36): the expirations, the stock and the notifications commit together.
     * The order's listener runs AFTER_COMMIT, so it only sees an expiration that was really saved.
     */
    @Bean
    fun expireDueReservationsUseCase(
        reservationRepository: ReservationRepository,
        lotStockRepository: LotStockRepository,
        reservationsExpiredNotifier: ReservationsExpiredNotifier,
        clock: Clock,
        transactionTemplate: TransactionTemplate,
        @Value("\${ticketrush.inventory.expiration.batch-size:100}") batchSize: Int,
    ): ExpireDueReservationsUseCase {
        val service = ExpireDueReservationsService(
            reservationRepository,
            lotStockRepository,
            reservationsExpiredNotifier,
            clock,
            batchSize,
        )
        return object : ExpireDueReservationsUseCase {
            override fun expireDue(): Int = transactionTemplate.execute { service.expireDue() }!!
        }
    }
}
