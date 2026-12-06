package com.reynanfc.ticketrush.inventory.adapter.`in`.web

import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ReserveTicketsUseCase
import com.reynanfc.ticketrush.inventory.domain.exception.InsufficientStockException
import com.reynanfc.ticketrush.inventory.domain.exception.LotStockNotFoundException
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.ORDER_ID
import com.reynanfc.ticketrush.inventory.fixtures.ReserveTicketsCommandFixtures
import com.reynanfc.ticketrush.inventory.fixtures.ReserveTicketsCommandFixtures.aReserveTicketsCommand
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.aReservation
import com.reynanfc.ticketrush.inventory.fixtures.web.ReserveTicketsRequestDTOFixtures.aReserveTicketsRequest
import com.reynanfc.ticketrush.inventory.fixtures.web.ReserveTicketsRequestDTOFixtures.anItem
import org.mockito.BDDMockito.given
import org.mockito.BDDMockito.then
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.dao.CannotAcquireLockException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.post
import tools.jackson.databind.json.JsonMapper
import kotlin.test.Test

// Web slice: only ReservationController, the exception handlers (inventory + global) and Jackson/validation are loaded.
// The use case is a Mockito mock: a test that expects a business error makes the mock throw it.
// The default request (fixtures/web) maps to the default command (aReserveTicketsCommand), so the mock matches it.
@WebMvcTest(ReservationController::class)
class ReservationControllerTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @MockitoBean
    private lateinit var reserveTicketsUseCase: ReserveTicketsUseCase

    private fun postReservation(body: Any): ResultActionsDsl =
        mockMvc.post("/reservations") {
            contentType = MediaType.APPLICATION_JSON
            content = jsonMapper.writeValueAsString(body)
        }

    @Test
    fun `should return 201 with one reservation per item`() {
        val reservation = aReservation(lotId = LOT_ID, quantity = 2)
        val otherReservation = aReservation(lotId = OTHER_LOT_ID, quantity = 1)
        val command = aReserveTicketsCommand(
            items = listOf(ReserveTicketsCommandFixtures.anItem(LOT_ID, 2), ReserveTicketsCommandFixtures.anItem(OTHER_LOT_ID, 1)),
        )
        given(reserveTicketsUseCase.reserve(command)).willReturn(listOf(reservation, otherReservation))

        postReservation(aReserveTicketsRequest(items = listOf(anItem(LOT_ID, 2), anItem(OTHER_LOT_ID, 1))))
            .andExpect {
                status { isCreated() }
                jsonPath("$.length()") { value(2) }
                jsonPath("$[0].id") { value(reservation.id.toString()) }
                jsonPath("$[0].orderId") { value(ORDER_ID.toString()) }
                jsonPath("$[0].lotId") { value(LOT_ID.toString()) }
                jsonPath("$[0].quantity") { value(2) }
                jsonPath("$[0].status") { value("PENDING") }
                jsonPath("$[0].expiresAt") { value("2026-12-05T18:10:00Z") }
                jsonPath("$[1].lotId") { value(OTHER_LOT_ID.toString()) }
            }

        then(reserveTicketsUseCase).should().reserve(command)
    }

    @Test
    fun `should return 400 when there are no items`() {
        postReservation(aReserveTicketsRequest(items = emptyList()))
            .andExpect {
                status { isBadRequest() }
                jsonPath("$.fieldErrors[0].field") { value("items") }
            }

        verifyNoInteractions(reserveTicketsUseCase)
    }

    @Test
    fun `should return 400 when a quantity is not positive`() {
        postReservation(aReserveTicketsRequest(items = listOf(anItem(quantity = 0))))
            .andExpect {
                status { isBadRequest() }
                jsonPath("$.fieldErrors[0].field") { value("items[0].quantity") }
            }

        verifyNoInteractions(reserveTicketsUseCase)
    }

    // The command's init rejects it (IllegalArgumentException) and GlobalExceptionHandler answers.
    @Test
    fun `should return 400 when the same lot appears twice`() {
        postReservation(aReserveTicketsRequest(items = listOf(anItem(LOT_ID, 1), anItem(LOT_ID, 1))))
            .andExpect {
                status { isBadRequest() }
                jsonPath("$.message") { value("Duplicate lotId is not allowed in reservation items") }
            }

        verifyNoInteractions(reserveTicketsUseCase)
    }

    @Test
    fun `should return 404 when a lot has no stock`() {
        given(reserveTicketsUseCase.reserve(aReserveTicketsCommand())).willThrow(LotStockNotFoundException(LOT_ID))

        postReservation(aReserveTicketsRequest())
            .andExpect {
                status { isNotFound() }
                jsonPath("$.status") { value(404) }
                jsonPath("$.message") { value("Stock for lot $LOT_ID not found") }
                jsonPath("$.path") { value("/reservations") }
            }
    }

    @Test
    fun `should return 409 when there are not enough tickets`() {
        given(reserveTicketsUseCase.reserve(aReserveTicketsCommand())).willThrow(InsufficientStockException(LOT_ID, requested = 2, available = 1))

        postReservation(aReserveTicketsRequest())
            .andExpect {
                status { isConflict() }
                jsonPath("$.status") { value(409) }
                jsonPath("$.message") { value("Lot $LOT_ID has 1 tickets available, but 2 were requested") }
            }
    }

    // UNIQUE (order_id, lot_id): the same order sent again (ADR 0005).
    @Test
    fun `should return 409 when the order already has a reservation`() {
        given(reserveTicketsUseCase.reserve(aReserveTicketsCommand()))
            .willThrow(DataIntegrityViolationException("duplicate key value violates unique constraint \"reservations_order_lot_unique\""))

        postReservation(aReserveTicketsRequest())
            .andExpect {
                status { isConflict() }
                jsonPath("$.status") { value(409) }
            }
    }

    // Lock timeout (ADR 0004): the lot is too disputed right now, the client can try again.
    @Test
    fun `should return 503 with Retry-After when the stock lock times out`() {
        given(reserveTicketsUseCase.reserve(aReserveTicketsCommand())).willThrow(CannotAcquireLockException("canceling statement due to lock timeout"))

        postReservation(aReserveTicketsRequest())
            .andExpect {
                status { isServiceUnavailable() }
                header { string(HttpHeaders.RETRY_AFTER, "1") }
                jsonPath("$.status") { value(503) }
            }
    }
}
