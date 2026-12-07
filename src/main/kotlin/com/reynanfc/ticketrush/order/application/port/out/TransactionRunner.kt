package com.reynanfc.ticketrush.order.application.port.out

/**
 * Runs a block in its own transaction: everything in it commits together, or nothing does.
 *
 * A port instead of TransactionTemplate in the service, because CreateOrderService needs **two** transactions
 * in one use case (the second one records a REJECTED order after the first rolled back), so the boundary
 * cannot be a decorator around the whole use case like the catalog's. The service stays free of Spring.
 */
interface TransactionRunner {

    fun inTransaction(block: () -> Unit)
}
