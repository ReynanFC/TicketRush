package com.reynanfc.ticketrush.order.config

import com.reynanfc.ticketrush.catalog.api.query.PurchasableLotQuery
import com.reynanfc.ticketrush.inventory.api.InventoryReservations
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CancelOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CreateOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.ExpireOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.GetOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.PayOrderUseCase
import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.application.port.out.TransactionRunner
import com.reynanfc.ticketrush.order.application.service.CancelOrderService
import com.reynanfc.ticketrush.order.application.service.CreateOrderService
import com.reynanfc.ticketrush.order.application.service.ExpireOrderService
import com.reynanfc.ticketrush.order.application.service.GetOrderService
import com.reynanfc.ticketrush.order.application.service.OrderActionExecutor
import com.reynanfc.ticketrush.order.application.service.PayOrderService
import com.reynanfc.ticketrush.order.domain.model.Order
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID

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

    @Bean
    fun orderActionExecutor(inventoryReservations: InventoryReservations): OrderActionExecutor =
        OrderActionExecutor(inventoryReservations)

    /**
     * One transaction around the whole use case, like the catalog's: the order's save and the inventory's
     * confirm join it, so a refused confirmation also undoes the order's change.
     */
    @Bean
    fun payOrderUseCase(
        orderRepository: OrderRepository,
        orderActionExecutor: OrderActionExecutor,
        transactionTemplate: TransactionTemplate,
    ): PayOrderUseCase {
        val service = PayOrderService(orderRepository, orderActionExecutor)
        return object : PayOrderUseCase {
            override fun pay(orderId: UUID): Order = transactionTemplate.execute { service.pay(orderId) }!!
        }
    }

    /** Same boundary as [payOrderUseCase]: the order's save and the inventory's release commit together. */
    @Bean
    fun cancelOrderUseCase(
        orderRepository: OrderRepository,
        orderActionExecutor: OrderActionExecutor,
        transactionTemplate: TransactionTemplate,
    ): CancelOrderUseCase {
        val service = CancelOrderService(orderRepository, orderActionExecutor)
        return object : CancelOrderUseCase {
            override fun cancel(orderId: UUID): Order = transactionTemplate.execute { service.cancel(orderId) }!!
        }
    }

    /**
     * REQUIRES_NEW, not the shared template's REQUIRED. The listener runs AFTER_COMMIT: the inventory's transaction
     * already committed, but it is still bound to the thread. With REQUIRED the save would join it and never be
     * committed, with no error at all. REQUIRES_NEW opens a real, separate transaction.
     */
    @Bean
    fun expireOrderUseCase(
        orderRepository: OrderRepository,
        orderActionExecutor: OrderActionExecutor,
        transactionManager: PlatformTransactionManager,
    ): ExpireOrderUseCase {
        val service = ExpireOrderService(orderRepository, orderActionExecutor)
        val newTransaction = TransactionTemplate(transactionManager).apply {
            propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
        }
        return object : ExpireOrderUseCase {
            override fun expire(orderId: UUID) {
                newTransaction.executeWithoutResult { service.expire(orderId) }
            }
        }
    }

    /** No TransactionTemplate: it only reads, and the repository's findById already runs in a read-only transaction. */
    @Bean
    fun getOrderUseCase(orderRepository: OrderRepository): GetOrderUseCase = GetOrderService(orderRepository)
}
