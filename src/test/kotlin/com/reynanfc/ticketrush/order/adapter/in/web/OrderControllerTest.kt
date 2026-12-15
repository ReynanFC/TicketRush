package com.reynanfc.ticketrush.order.adapter.`in`.web

import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CancelOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CreateOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.GetOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.PayOrderUseCase
import com.reynanfc.ticketrush.order.domain.exception.ConcurrentOrderUpdateException
import com.reynanfc.ticketrush.order.domain.exception.DuplicateSectorException
import com.reynanfc.ticketrush.order.domain.exception.IdempotencyKeyReusedException
import com.reynanfc.ticketrush.order.domain.exception.ItemsFromDifferentEventsException
import com.reynanfc.ticketrush.order.domain.exception.LotNotOnSaleException
import com.reynanfc.ticketrush.order.domain.exception.OrderNotFoundException
import com.reynanfc.ticketrush.order.domain.exception.OrderTransitionNotAllowedException
import com.reynanfc.ticketrush.order.domain.exception.PaymentTooLateException
import com.reynanfc.ticketrush.order.domain.exception.TooManyTicketsException
import com.reynanfc.ticketrush.order.domain.exception.UnknownLotsException
import com.reynanfc.ticketrush.order.domain.state.Cancelled
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import com.reynanfc.ticketrush.order.domain.state.Paid
import com.reynanfc.ticketrush.order.fixtures.CreateOrderFixtures.aCreateOrderCommand
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.EVENT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.IDEMPOTENCY_KEY
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.LOT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.OTHER_EVENT_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.SECTOR_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.USER_ID
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOrder
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOrderAwaitingPayment
import com.reynanfc.ticketrush.order.fixtures.web.CreateOrderRequestDTOFixtures.aCreateOrderRequest
import com.reynanfc.ticketrush.order.fixtures.web.CreateOrderRequestDTOFixtures.anOrderItemRequest
import org.junit.jupiter.api.Nested
import org.mockito.BDDMockito.given
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.dao.CannotAcquireLockException
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import tools.jackson.databind.json.JsonMapper
import java.util.UUID
import kotlin.test.Test

/**
 * Web slice: only OrderController, the exception handlers (order + global) and Jackson/validation are loaded.
 * No database. The use cases are Mockito mocks, like in EventControllerTest, so the domain rules do NOT run here:
 * a test that expects a business error makes the mock throw it. What is tested is the HTTP translation.
 *
 * Status rule (see OrderExceptionHandler): 404 the order does not exist; 422 the request breaks a rule of the order
 * or points to lots that cannot be bought; 409 it clashes with the order's state or with another request;
 * 503 + Retry-After the stock lock timed out.
 *
 * POST /orders sends the Idempotency-Key header by default ([IDEMPOTENCY_KEY]); the tests about the header itself
 * (#39) send none, an empty one or one that is not a UUID. What a repeated key does is the use case's job, tested in
 * `CreateOrderServiceTest` and `OrderConcurrencyTest`.
 */
@WebMvcTest(OrderController::class)
class OrderControllerTest {

    companion object {
        private const val BASE_URL = "http://localhost/orders"
    }

    @Autowired private lateinit var mockMvc: MockMvc
    @Autowired private lateinit var jsonMapper: JsonMapper

    @MockitoBean private lateinit var createOrderUseCase: CreateOrderUseCase
    @MockitoBean private lateinit var getOrderUseCase: GetOrderUseCase
    @MockitoBean private lateinit var payOrderUseCase: PayOrderUseCase
    @MockitoBean private lateinit var cancelOrderUseCase: CancelOrderUseCase

    /** [idempotencyKey] null sends no header at all. */
    private fun postOrder(body: Any, idempotencyKey: String? = IDEMPOTENCY_KEY.toString()) = mockMvc.post("/orders") {
        contentType = MediaType.APPLICATION_JSON
        content = jsonMapper.writeValueAsString(body)
        idempotencyKey?.let { header(OrderController.IDEMPOTENCY_KEY_HEADER, it) }
    }

    /** The command the default request becomes: the default body plus the default header. */
    private fun theCommand() = aCreateOrderCommand(idempotencyKey = IDEMPOTENCY_KEY)

    @Nested
    inner class CreateOrder {

        @Test
        fun `should return 201 with the Location header and the order awaiting payment`() {
            val order = anOrderAwaitingPayment()
            given(createOrderUseCase.create(theCommand())).willReturn(order)

            postOrder(aCreateOrderRequest()).andExpect {
                status { isCreated() }
                header { string(HttpHeaders.LOCATION, "$BASE_URL/${order.id}") }
                jsonPath("$.id") { value(order.id.toString()) }
                jsonPath("$.userId") { value(USER_ID.toString()) }
                jsonPath("$.eventId") { value(EVENT_ID.toString()) }
                jsonPath("$.status") { value("AWAITING_PAYMENT") }
                jsonPath("$.totalCents") { value(30_000) }
                jsonPath("$.items.length()") { value(1) }
                jsonPath("$.items[0].sectorId") { value(SECTOR_ID.toString()) }
                jsonPath("$.items[0].lotId") { value(LOT_ID.toString()) }
                jsonPath("$.items[0].quantity") { value(2) }
                jsonPath("$.items[0].unitPriceCents") { value(15_000) }
                jsonPath("$.items[0].totalCents") { value(30_000) }
            }
        }

        /** Not enough tickets is a normal outcome (ADR 0006): the order exists, so it is still 201. */
        @Test
        fun `should return 201 with a rejected order when there are not enough tickets`() {
            val order = anOrder().apply { apply(OrderEvent.StockRejected) }
            given(createOrderUseCase.create(theCommand())).willReturn(order)

            postOrder(aCreateOrderRequest()).andExpect {
                status { isCreated() }
                header { string(HttpHeaders.LOCATION, "$BASE_URL/${order.id}") }
                jsonPath("$.status") { value("REJECTED") }
            }
        }

        @Test
        fun `should return 400 when there are no items`() {
            postOrder(aCreateOrderRequest(items = emptyList())).andExpect {
                status { isBadRequest() }
                jsonPath("$.fieldErrors[0].field") { value("items") }
            }

            verifyNoInteractions(createOrderUseCase)
        }

        @Test
        fun `should return 400 when a quantity is not positive`() {
            postOrder(aCreateOrderRequest(items = listOf(anOrderItemRequest(quantity = 0)))).andExpect {
                status { isBadRequest() }
                jsonPath("$.fieldErrors[0].field") { value("items[0].quantity") }
            }

            verifyNoInteractions(createOrderUseCase)
        }

        @Test
        fun `should return 400 when the userId is missing`() {
            postOrder(mapOf("items" to listOf(mapOf("lotId" to LOT_ID, "quantity" to 1)))).andExpect {
                status { isBadRequest() }
            }

            verifyNoInteractions(createOrderUseCase)
        }

        @Test
        fun `should return 422 when there are more than 4 tickets`() {
            given(createOrderUseCase.create(theCommand())).willThrow(TooManyTicketsException(5, 4))

            postOrder(aCreateOrderRequest()).andExpect {
                status { isUnprocessableContent() }
                jsonPath("$.message") { value("An order can have at most 4 tickets, but 5 were requested") }
            }
        }

        @Test
        fun `should return 422 when the items are from different events`() {
            given(createOrderUseCase.create(theCommand()))
                .willThrow(ItemsFromDifferentEventsException(setOf(EVENT_ID, OTHER_EVENT_ID)))

            postOrder(aCreateOrderRequest()).andExpect { status { isUnprocessableContent() } }
        }

        @Test
        fun `should return 422 when a sector appears twice`() {
            given(createOrderUseCase.create(theCommand())).willThrow(DuplicateSectorException(SECTOR_ID))

            postOrder(aCreateOrderRequest()).andExpect { status { isUnprocessableContent() } }
        }

        @Test
        fun `should return 422 when a lot does not exist`() {
            given(createOrderUseCase.create(theCommand())).willThrow(UnknownLotsException(setOf(LOT_ID)))

            postOrder(aCreateOrderRequest()).andExpect { status { isUnprocessableContent() } }
        }

        @Test
        fun `should return 422 when a lot is not on sale`() {
            given(createOrderUseCase.create(theCommand())).willThrow(LotNotOnSaleException(LOT_ID))

            postOrder(aCreateOrderRequest()).andExpect {
                status { isUnprocessableContent() }
                jsonPath("$.message") { value("Lot $LOT_ID is not on sale") }
            }
        }

        @Test
        fun `should return 422 when the Idempotency-Key was used for other items`() {
            val orderId = UUID.randomUUID()
            given(createOrderUseCase.create(theCommand()))
                .willThrow(IdempotencyKeyReusedException(IDEMPOTENCY_KEY, orderId))

            postOrder(aCreateOrderRequest()).andExpect {
                status { isUnprocessableContent() }
                jsonPath("$.message") {
                    value("Idempotency-Key $IDEMPOTENCY_KEY was already used by order $orderId with different items")
                }
            }
        }

        @Test
        fun `should return 400 when the Idempotency-Key is missing`() {
            postOrder(aCreateOrderRequest(), idempotencyKey = null).andExpect { status { isBadRequest() } }

            verifyNoInteractions(createOrderUseCase)
        }

        /** Spring turns a blank header into null, and a required header that converts to null counts as missing. */
        @Test
        fun `should return 400 when the Idempotency-Key is blank`() {
            postOrder(aCreateOrderRequest(), idempotencyKey = "  ").andExpect { status { isBadRequest() } }

            verifyNoInteractions(createOrderUseCase)
        }

        @Test
        fun `should return 400 when the Idempotency-Key is not a UUID`() {
            postOrder(aCreateOrderRequest(), idempotencyKey = "not-a-uuid").andExpect {
                status { isBadRequest() }
                jsonPath("$.fieldErrors[0].field") { value(OrderController.IDEMPOTENCY_KEY_HEADER) }
                jsonPath("$.fieldErrors[0].message") { value("must be a valid UUID") }
            }

            verifyNoInteractions(createOrderUseCase)
        }

        @Test
        fun `should return 503 with Retry-After when the stock lock times out`() {
            given(createOrderUseCase.create(theCommand())).willThrow(CannotAcquireLockException("lock timeout"))

            postOrder(aCreateOrderRequest()).andExpect {
                status { isServiceUnavailable() }
                header { string(HttpHeaders.RETRY_AFTER, "1") }
            }
        }
    }

    @Nested
    inner class GetOrder {

        @Test
        fun `should return 200 with the order`() {
            val order = anOrderAwaitingPayment()
            given(getOrderUseCase.get(order.id)).willReturn(order)

            mockMvc.get("/orders/${order.id}").andExpect {
                status { isOk() }
                jsonPath("$.id") { value(order.id.toString()) }
                jsonPath("$.status") { value("AWAITING_PAYMENT") }
            }
        }

        @Test
        fun `should return 404 when the order does not exist`() {
            val orderId = UUID.randomUUID()
            given(getOrderUseCase.get(orderId)).willThrow(OrderNotFoundException(orderId))

            mockMvc.get("/orders/$orderId").andExpect {
                status { isNotFound() }
                jsonPath("$.message") { value("Order $orderId not found") }
            }
        }

        @Test
        fun `should return 400 when the id is not a UUID`() {
            mockMvc.get("/orders/not-a-uuid").andExpect { status { isBadRequest() } }

            verifyNoInteractions(getOrderUseCase)
        }
    }

    @Nested
    inner class PayOrder {

        @Test
        fun `should return 200 with the paid order`() {
            val order = anOrderAwaitingPayment().apply { apply(OrderEvent.PaymentConfirmed) }
            given(payOrderUseCase.pay(order.id)).willReturn(order)

            mockMvc.post("/orders/${order.id}/pay").andExpect {
                status { isOk() }
                jsonPath("$.status") { value("PAID") }
            }
        }

        @Test
        fun `should return 404 when the order does not exist`() {
            val orderId = UUID.randomUUID()
            given(payOrderUseCase.pay(orderId)).willThrow(OrderNotFoundException(orderId))

            mockMvc.post("/orders/$orderId/pay").andExpect { status { isNotFound() } }
        }

        @Test
        fun `should return 409 when the order is not awaiting payment`() {
            val orderId = UUID.randomUUID()
            given(payOrderUseCase.pay(orderId))
                .willThrow(OrderTransitionNotAllowedException(orderId, Cancelled, OrderEvent.PaymentConfirmed))

            mockMvc.post("/orders/$orderId/pay").andExpect { status { isConflict() } }
        }

        @Test
        fun `should return 409 when the payment is too late`() {
            val orderId = UUID.randomUUID()
            given(payOrderUseCase.pay(orderId)).willThrow(PaymentTooLateException(orderId))

            mockMvc.post("/orders/$orderId/pay").andExpect {
                status { isConflict() }
                jsonPath("$.message") { value("The reservations of order $orderId expired before the payment") }
            }
        }

        @Test
        fun `should return 409 when another request changed the order at the same time`() {
            val orderId = UUID.randomUUID()
            given(payOrderUseCase.pay(orderId)).willThrow(ConcurrentOrderUpdateException(orderId))

            mockMvc.post("/orders/$orderId/pay").andExpect { status { isConflict() } }
        }
    }

    @Nested
    inner class CancelOrder {

        @Test
        fun `should return 200 with the cancelled order`() {
            val order = anOrderAwaitingPayment().apply { apply(OrderEvent.CancelRequested) }
            given(cancelOrderUseCase.cancel(order.id)).willReturn(order)

            mockMvc.post("/orders/${order.id}/cancel").andExpect {
                status { isOk() }
                jsonPath("$.status") { value("CANCELLED") }
            }
        }

        @Test
        fun `should return 409 when the order is already paid`() {
            val orderId = UUID.randomUUID()
            given(cancelOrderUseCase.cancel(orderId))
                .willThrow(OrderTransitionNotAllowedException(orderId, Paid, OrderEvent.CancelRequested))

            mockMvc.post("/orders/$orderId/cancel").andExpect { status { isConflict() } }
        }

        @Test
        fun `should return 404 when the order does not exist`() {
            val orderId = UUID.randomUUID()
            given(cancelOrderUseCase.cancel(orderId)).willThrow(OrderNotFoundException(orderId))

            mockMvc.post("/orders/$orderId/cancel").andExpect { status { isNotFound() } }
        }
    }
}
