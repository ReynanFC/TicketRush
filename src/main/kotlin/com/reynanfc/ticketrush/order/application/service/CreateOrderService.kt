package com.reynanfc.ticketrush.order.application.service

import com.reynanfc.ticketrush.catalog.api.query.PurchasableLot
import com.reynanfc.ticketrush.catalog.api.query.PurchasableLotQuery
import com.reynanfc.ticketrush.inventory.api.InventoryReservations
import com.reynanfc.ticketrush.inventory.api.StockUnavailableException
import com.reynanfc.ticketrush.order.application.port.`in`.command.CreateOrderCommand
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CreateOrderUseCase
import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.application.port.out.TransactionRunner
import com.reynanfc.ticketrush.order.domain.exception.DuplicateIdempotencyKeyException
import com.reynanfc.ticketrush.order.domain.exception.IdempotencyKeyReusedException
import com.reynanfc.ticketrush.order.domain.exception.LotNotOnSaleException
import com.reynanfc.ticketrush.order.domain.exception.UnknownLotsException
import com.reynanfc.ticketrush.order.domain.model.Order
import com.reynanfc.ticketrush.order.domain.model.PlacedItem
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * Creates an order: catalog lookup, the rules of ADR 0005, the reservation and the save.
 *
 * Two transactions, never one around the whole use case:
 * 1. reserve → apply(StockReserved) → save. If the inventory throws StockUnavailableException, this transaction
 *    rolls back (and it could not commit anyway: the failure marked it rollback-only, see #33).
 * 2. only then, apply(StockRejected) → save, in a fresh transaction: the REJECTED order is recorded (ADR 0006).
 *
 * The catalog lookup and the checks run before both: a lot that is unknown or not on sale saves nothing.
 *
 * Idempotency (#39): one order per (userId, idempotencyKey). A key already used returns its order before anything
 * else runs. Two requests with the same key at the same time both miss that find; the unique constraint lets only
 * one save, and the other catches [DuplicateIdempotencyKeyException] and returns the winner's order.
 */
class CreateOrderService(
    private val purchasableLotQuery: PurchasableLotQuery,
    private val inventoryReservations: InventoryReservations,
    private val orderRepository: OrderRepository,
    private val transactionRunner: TransactionRunner,
) : CreateOrderUseCase {

    override fun create(command: CreateOrderCommand): Order {
        log.debug(
            "Creating order: userId={}, idempotencyKey={}, items={}",
            command.userId, command.idempotencyKey, command.items,
        )

        findByIdempotencyKey(command)?.let { return replay(it, command) }

        val lotsById = findLotsOnSale(command)
        val order = Order.place(command.userId, toPlacedItems(command, lotsById), command.idempotencyKey)

        try {
            try {
                reserveAndSave(order)
            } catch (e: StockUnavailableException) {
                rejectAndSave(order, e)
            }
        } catch (e: DuplicateIdempotencyKeyException) {
            log.info("Lost the race to a twin request: userId={}, idempotencyKey={}", e.userId, e.idempotencyKey)

            val twin = checkNotNull(findByIdempotencyKey(command)) {
                "Order with idempotencyKey=${command.idempotencyKey} not found after a duplicate key violation"
            }

            return replay(twin, command)
        }

        return order
    }

    private fun findByIdempotencyKey(command: CreateOrderCommand): Order? =
        orderRepository.findByUserIdAndIdempotencyKey(command.userId, command.idempotencyKey)

    /**
     * Answers a repeated request with the order the key already created, as it is now (it may be PAID or EXPIRED
     * by then). Nothing is reserved or saved again.
     *
     * @throws IdempotencyKeyReusedException if the key comes back with other items
     */
    private fun replay(existing: Order, command: CreateOrderCommand): Order {
        val requested = command.items.map { it.lotId to it.quantity }
        if (!existing.hasSameItemsAs(requested)) {
            throw IdempotencyKeyReusedException(idempotencyKey = existing.idempotencyKey, orderId = existing.id)
        }

        log.info(
            "Idempotent replay: orderId={}, idempotencyKey={}, state={}",
            existing.id, existing.idempotencyKey, existing.state,
        )
        return existing
    }

    /**
     * The catalog's data for every requested lot, by lotId.
     *
     * @throws UnknownLotsException with only the lots the catalog did not return
     * @throws LotNotOnSaleException for the first lot that cannot be bought now (decided by the catalog)
     */
    private fun findLotsOnSale(command: CreateOrderCommand): Map<UUID, PurchasableLot> {
        val requestedLotIds = command.items.map { it.lotId }.toSet()
        val lotsById = purchasableLotQuery.findLots(requestedLotIds).associateBy { it.lotId }

        // What was asked minus what came back: whatever is left does not exist in the catalog.
        val missingLotIds = requestedLotIds - lotsById.keys
        if (missingLotIds.isNotEmpty()) throw UnknownLotsException(missingLotIds)

        lotsById.values.firstOrNull { !it.onSale }?.let { throw LotNotOnSaleException(it.lotId) }

        return lotsById
    }

    /** The price, sector and event come from the catalog; only the quantity comes from the buyer. */
    private fun toPlacedItems(command: CreateOrderCommand, lotsById: Map<UUID, PurchasableLot>): List<PlacedItem> =
        command.items.map { item ->
            val lot = lotsById.getValue(item.lotId)

            PlacedItem(
                eventId = lot.eventId,
                sectorId = lot.sectorId,
                lotId = lot.lotId,
                quantity = item.quantity,
                unitPriceCents = lot.priceCents,
            )
        }

    /** Transaction 1: hold the tickets and save the order AwaitingPayment, or neither. */
    private fun reserveAndSave(order: Order) {
        transactionRunner.inTransaction {
            inventoryReservations.reserve(
                order.id,
                order.items.map { InventoryReservations.Item(lotId = it.lotId, quantity = it.quantity) },
            )
            order.apply(OrderEvent.StockReserved)
            orderRepository.save(order)
        }

        log.info(
            "Order created: orderId={}, userId={}, eventId={}, tickets={}, totalCents={}, state={}",
            order.id, order.userId, order.eventId, order.items.sumOf { it.quantity }, order.totalCents, order.state,
        )
    }

    /** Transaction 2: record the REJECTED order (ADR 0006). A lack of stock is a normal outcome, not a WARN. */
    private fun rejectAndSave(order: Order, cause: StockUnavailableException) {
        transactionRunner.inTransaction {
            order.apply(OrderEvent.StockRejected)
            orderRepository.save(order)
        }

        log.info(
            "Order rejected for lack of stock: orderId={}, userId={}, lotId={}, requested={}, available={}",
            order.id, order.userId, cause.lotId, cause.requested, cause.available,
        )
    }

    companion object {
        private val log = LoggerFactory.getLogger(CreateOrderService::class.java)
    }
}
