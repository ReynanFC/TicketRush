package com.reynanfc.ticketrush.order.domain.model

import com.reynanfc.ticketrush.order.domain.exception.DuplicateSectorException
import com.reynanfc.ticketrush.order.domain.exception.ItemsFromDifferentEventsException
import com.reynanfc.ticketrush.order.domain.exception.TooManyTicketsException
import com.reynanfc.ticketrush.order.domain.state.Created
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.EVENT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.LOT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.OTHER_EVENT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.SECTOR_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.USER_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.aPlacedItem
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOrder
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOtherSectorItem
import org.junit.jupiter.api.Nested
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Unit tests for [Order.place], the rules of ADR 0005 checked when the order is placed:
 * - the order is born in `Created`, with the event and the prices copied from the items;
 * - the items cannot be empty, must be from one event and cannot repeat a sector;
 * - the quantities add up to at most [Order.MAX_TICKETS].
 *
 * The state machine is tested in `OrderStateTest` and `OrderApplyTest`.
 */
class OrderTest {

    @Nested
    inner class Place {

        @Test
        fun `should create the order in Created with the event and the items`() {
            val order = anOrder(items = listOf(aPlacedItem(quantity = 2, unitPriceCents = 15000), anOtherSectorItem()))

            assertEquals(Created, order.state)
            assertEquals(USER_ID, order.userId)
            assertEquals(EVENT_ID, order.eventId)
            assertEquals(listOf(LOT_ID, OTHER_LOT_ID), order.items.map { it.lotId })
            assertEquals(SECTOR_ID, order.items.first().sectorId)
            assertEquals(2, order.items.first().quantity)
            assertEquals(15000, order.items.first().unitPriceCents)
        }

        @Test
        fun `should add up the total from the copied prices`() {
            val order = anOrder(
                items = listOf(
                    aPlacedItem(quantity = 2, unitPriceCents = 15000),
                    anOtherSectorItem(quantity = 1, unitPriceCents = 40000),
                ),
            )

            assertEquals(70000, order.totalCents)
        }

        @Test
        fun `should reject an order without items`() {
            assertFailsWith<IllegalArgumentException> {
                anOrder(items = emptyList())
            }
        }

        @Test
        fun `should reject items from different events`() {
            val exception = assertFailsWith<ItemsFromDifferentEventsException> {
                anOrder(items = listOf(aPlacedItem(), anOtherSectorItem().copy(eventId = OTHER_EVENT_ID)))
            }

            assertEquals(setOf(EVENT_ID, OTHER_EVENT_ID), exception.eventIds)
        }

        @Test
        fun `should reject the same sector twice`() {
            val exception = assertFailsWith<DuplicateSectorException> {
                anOrder(items = listOf(aPlacedItem(quantity = 1), aPlacedItem(lotId = OTHER_LOT_ID, quantity = 1)))
            }

            assertEquals(SECTOR_ID, exception.sectorId)
        }

        /** The limit is on the sum of the quantities, not on the number of items. */
        @Test
        fun `should reject more than 4 tickets in total`() {
            val exception = assertFailsWith<TooManyTicketsException> {
                anOrder(items = listOf(aPlacedItem(quantity = 3), anOtherSectorItem(quantity = 2)))
            }

            assertEquals(5, exception.requested)
            assertEquals(Order.MAX_TICKETS, exception.max)
        }

        @Test
        fun `should accept exactly 4 tickets`() {
            val order = anOrder(items = listOf(aPlacedItem(quantity = 3), anOtherSectorItem(quantity = 1)))

            assertEquals(4, order.items.sumOf { it.quantity })
        }
    }
}
