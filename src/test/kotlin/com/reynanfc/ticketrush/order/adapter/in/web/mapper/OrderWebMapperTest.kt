package com.reynanfc.ticketrush.order.adapter.`in`.web.mapper

import com.reynanfc.ticketrush.order.domain.state.AwaitingPayment
import com.reynanfc.ticketrush.order.domain.state.Cancelled
import com.reynanfc.ticketrush.order.domain.state.Created
import com.reynanfc.ticketrush.order.domain.state.Expired
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import com.reynanfc.ticketrush.order.domain.state.Paid
import com.reynanfc.ticketrush.order.domain.state.Rejected
import com.reynanfc.ticketrush.order.fixtures.CreateOrderFixtures.aCreateOrderCommand
import com.reynanfc.ticketrush.order.fixtures.CreateOrderFixtures.anItem
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.EVENT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.IDEMPOTENCY_KEY
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.LOT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.SECTOR_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.USER_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.aPlacedItem
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOrder
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOrderAwaitingPayment
import com.reynanfc.ticketrush.order.fixtures.web.CreateOrderRequestDTOFixtures.aCreateOrderRequest
import com.reynanfc.ticketrush.order.fixtures.web.CreateOrderRequestDTOFixtures.anOrderItemRequest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Unit tests for [OrderWebMapper]: request → command, order → response, and the API name of every state. */
class OrderWebMapperTest {

    @Test
    fun `should turn the request and the Idempotency-Key into the command`() {
        val request = aCreateOrderRequest(
            items = listOf(anOrderItemRequest(lotId = LOT_ID, quantity = 2), anOrderItemRequest(lotId = OTHER_LOT_ID, quantity = 1)),
        )

        val command = OrderWebMapper.toCommand(request, IDEMPOTENCY_KEY)

        assertEquals(
            aCreateOrderCommand(
                items = listOf(anItem(lotId = LOT_ID, quantity = 2), anItem(lotId = OTHER_LOT_ID, quantity = 1)),
                idempotencyKey = IDEMPOTENCY_KEY,
            ),
            command,
        )
    }

    @Test
    fun `should turn the order into the response with its items and totals`() {
        val order = anOrderAwaitingPayment(items = listOf(aPlacedItem(quantity = 2, unitPriceCents = 15_000)))

        val response = OrderWebMapper.toResponse(order)

        assertEquals(order.id, response.id)
        assertEquals(USER_ID, response.userId)
        assertEquals(EVENT_ID, response.eventId)
        assertEquals("AWAITING_PAYMENT", response.status)
        assertEquals(30_000, response.totalCents)
        val item = response.items.single()
        assertEquals(SECTOR_ID, item.sectorId)
        assertEquals(LOT_ID, item.lotId)
        assertEquals(2, item.quantity)
        assertEquals(15_000, item.unitPriceCents)
        assertEquals(30_000, item.totalCents)
    }

    @Test
    fun `should name every state for the API`() {
        assertEquals("CREATED", OrderWebMapper.toStatus(Created))
        assertEquals("AWAITING_PAYMENT", OrderWebMapper.toStatus(AwaitingPayment))
        assertEquals("PAID", OrderWebMapper.toStatus(Paid))
        assertEquals("CANCELLED", OrderWebMapper.toStatus(Cancelled))
        assertEquals("EXPIRED", OrderWebMapper.toStatus(Expired))
        assertEquals("REJECTED", OrderWebMapper.toStatus(Rejected))
    }

    @Test
    fun `should use the current state of the order`() {
        val order = anOrder().apply { apply(OrderEvent.StockRejected) }

        assertEquals("REJECTED", OrderWebMapper.toResponse(order).status)
    }
}
