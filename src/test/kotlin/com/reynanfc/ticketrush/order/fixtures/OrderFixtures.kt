package com.reynanfc.ticketrush.order.fixtures

import com.reynanfc.ticketrush.order.domain.model.Order
import com.reynanfc.ticketrush.order.domain.model.PlacedItem
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import java.util.UUID

/**
 * Fake data for the order tests: valid by default, so each test overrides only what matters.
 */
object OrderFixtures {

    val USER_ID: UUID = UUID.fromString("00000000-0000-0000-0000-00000000d001")
    val EVENT_ID: UUID = UUID.fromString("00000000-0000-0000-0000-00000000e001")
    val OTHER_EVENT_ID: UUID = UUID.fromString("00000000-0000-0000-0000-00000000e002")

    val SECTOR_ID: UUID = UUID.fromString("00000000-0000-0000-0000-00000000b001")
    val LOT_ID: UUID = UUID.fromString("00000000-0000-0000-0000-00000000a001")

    /** Another sector of the same event, with its own lot. */
    val OTHER_SECTOR_ID: UUID = UUID.fromString("00000000-0000-0000-0000-00000000b002")
    val OTHER_LOT_ID: UUID = UUID.fromString("00000000-0000-0000-0000-00000000a002")

    /** A known Idempotency-Key, for the tests that send it twice or expect it in a command. */
    val IDEMPOTENCY_KEY: UUID = UUID.fromString("00000000-0000-0000-0000-00000000c001")

    fun aPlacedItem(
        eventId: UUID = EVENT_ID,
        sectorId: UUID = SECTOR_ID,
        lotId: UUID = LOT_ID,
        quantity: Int = 2,
        unitPriceCents: Long = 15000,
    ) = PlacedItem(
        eventId = eventId,
        sectorId = sectorId,
        lotId = lotId,
        quantity = quantity,
        unitPriceCents = unitPriceCents,
    )

    fun anOtherSectorItem(
        quantity: Int = 1,
        unitPriceCents: Long = 40000,
    ) = aPlacedItem(sectorId = OTHER_SECTOR_ID, lotId = OTHER_LOT_ID, quantity = quantity, unitPriceCents = unitPriceCents)

    /**
     * A new order, in Created. A random key by default: each order is another purchase, so a test can save several
     * orders of the same buyer without hitting the unique (userId, idempotencyKey).
     */
    fun anOrder(
        userId: UUID = USER_ID,
        items: List<PlacedItem> = listOf(aPlacedItem()),
        idempotencyKey: UUID = UUID.randomUUID(),
    ) = Order.place(userId = userId, items = items, idempotencyKey = idempotencyKey)

    /** A new order whose tickets were held: AwaitingPayment, ready to be paid or cancelled. */
    fun anOrderAwaitingPayment(
        userId: UUID = USER_ID,
        items: List<PlacedItem> = listOf(aPlacedItem()),
        idempotencyKey: UUID = UUID.randomUUID(),
    ) = anOrder(userId, items, idempotencyKey).apply { apply(OrderEvent.StockReserved) }
}
