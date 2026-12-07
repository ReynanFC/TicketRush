package com.reynanfc.ticketrush.order.config

import com.reynanfc.ticketrush.catalog.api.query.PurchasableLotQuery
import com.reynanfc.ticketrush.inventory.api.InventoryReservations
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CreateOrderUseCase
import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.application.port.out.TransactionRunner
import com.reynanfc.ticketrush.order.application.service.CreateOrderService
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.transaction.support.TransactionTemplate

/**
 * Wires the order use cases into Spring, outside the core, so the services stay free of annotations.
 */
@Configuration
class OrderConfiguration {

    /** Each block is its own transaction, as long as the caller has none (see [createOrderUseCase]). */
    @Bean
    fun orderTransactionRunner(transactionTemplate: TransactionTemplate): TransactionRunner =
        object : TransactionRunner {
            override fun inTransaction(block: () -> Unit) {
                transactionTemplate.executeWithoutResult { block() }
            }
        }

    /**
     * Not wrapped in a transaction on purpose, unlike the catalog's use cases: the service opens its own two.
     * Wrapped in one, the second block would join the first, already rollback-only, and the REJECTED order
     * could never be saved.
     */
    @Bean
    fun createOrderUseCase(
        purchasableLotQuery: PurchasableLotQuery,
        inventoryReservations: InventoryReservations,
        orderRepository: OrderRepository,
        orderTransactionRunner: TransactionRunner,
    ): CreateOrderUseCase =
        CreateOrderService(purchasableLotQuery, inventoryReservations, orderRepository, orderTransactionRunner)
}
