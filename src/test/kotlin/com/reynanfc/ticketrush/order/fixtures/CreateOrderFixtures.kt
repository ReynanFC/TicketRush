package com.reynanfc.ticketrush.order.fixtures

import com.reynanfc.ticketrush.catalog.api.query.PurchasableLot
import com.reynanfc.ticketrush.order.application.port.`in`.command.CreateOrderCommand
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.EVENT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.LOT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.OTHER_SECTOR_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.SECTOR_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.USER_ID
import java.util.UUID

/**
 * Fake data for the create-order tests: a lot on sale by default; each test overrides only what matters.
 */
object CreateOrderFixtures {

    fun aPurchasableLot(
        lotId: UUID = LOT_ID,
        sectorId: UUID = SECTOR_ID,
        eventId: UUID = EVENT_ID,
        priceCents: Long = 15_000,
        onSale: Boolean = true,
    ) = PurchasableLot(
        lotId = lotId,
        sectorId = sectorId,
        eventId = eventId,
        priceCents = priceCents,
        onSale = onSale,
    )

    /** Another sector of the same event, on sale too. */
    fun anOtherPurchasableLot(priceCents: Long = 40_000) =
        aPurchasableLot(lotId = OTHER_LOT_ID, sectorId = OTHER_SECTOR_ID, priceCents = priceCents)

    /**
     * A random key by default: every call is a new purchase, as when the buyer opens the checkout again. A test about
     * retries (#39) passes the same key to both calls.
     */
    fun aCreateOrderCommand(
        userId: UUID = USER_ID,
        items: List<CreateOrderCommand.Item> = listOf(anItem()),
        idempotencyKey: UUID = UUID.randomUUID(),
    ) = CreateOrderCommand(userId = userId, idempotencyKey = idempotencyKey, items = items)

    fun anItem(
        lotId: UUID = LOT_ID,
        quantity: Int = 2,
    ) = CreateOrderCommand.Item(lotId = lotId, quantity = quantity)
}
