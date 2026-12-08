package com.reynanfc.ticketrush.order

import com.reynanfc.ticketrush.TestcontainersConfiguration
import com.reynanfc.ticketrush.catalog.adapter.out.persistence.repository.SpringDataEventRepository
import com.reynanfc.ticketrush.catalog.application.port.`in`.command.PublishEventCommand
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.AddLotUseCase
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.AddSectorUseCase
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.CreateEventUseCase
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.PublishEventUseCase
import com.reynanfc.ticketrush.catalog.fixtures.AddLotCommandFixtures.anAddLotCommand
import com.reynanfc.ticketrush.catalog.fixtures.AddSectorCommandFixtures.anAddSectorCommand
import com.reynanfc.ticketrush.catalog.fixtures.CreateEventCommandFixtures.aCreateEventCommand
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository.SpringDataLotStockRepository
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository.SpringDataReservationRepository
import com.reynanfc.ticketrush.inventory.application.port.out.LotStockRepository
import com.reynanfc.ticketrush.inventory.domain.enums.ReservationStatus
import com.reynanfc.ticketrush.order.adapter.out.persistence.repository.SpringDataOrderRepository
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CancelOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CreateOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.PayOrderUseCase
import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.domain.exception.PaymentTooLateException
import com.reynanfc.ticketrush.order.domain.model.Order
import com.reynanfc.ticketrush.order.domain.state.AwaitingPayment
import com.reynanfc.ticketrush.order.domain.state.Cancelled
import com.reynanfc.ticketrush.order.domain.state.Paid
import com.reynanfc.ticketrush.order.fixtures.CreateOrderFixtures.aCreateOrderCommand
import com.reynanfc.ticketrush.order.fixtures.CreateOrderFixtures.anItem
import org.junit.jupiter.api.AfterEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

/**
 * Integration tests for paying and cancelling an order with the real beans over Postgres. They prove that:
 * - paying saves the order Paid and confirms its reservations, without touching the stock again;
 * - cancelling saves the order Cancelled, releases its reservations and gives the tickets back to the stock;
 * - paying after the inventory expired the reservations rolls back: the order stays AwaitingPayment.
 *
 * Until #36 there is no expiration job, so the test expires the reservation straight in the table.
 */
@SpringBootTest
@Import(TestcontainersConfiguration::class)
class PayAndCancelOrderIntegrationTest {

    @Autowired private lateinit var createOrder: CreateOrderUseCase
    @Autowired private lateinit var payOrder: PayOrderUseCase
    @Autowired private lateinit var cancelOrder: CancelOrderUseCase
    @Autowired private lateinit var orderRepository: OrderRepository
    @Autowired private lateinit var lotStockRepository: LotStockRepository

    @Autowired private lateinit var createEvent: CreateEventUseCase
    @Autowired private lateinit var addSector: AddSectorUseCase
    @Autowired private lateinit var addLot: AddLotUseCase
    @Autowired private lateinit var publishEvent: PublishEventUseCase

    @Autowired private lateinit var springDataOrderRepository: SpringDataOrderRepository
    @Autowired private lateinit var springDataReservationRepository: SpringDataReservationRepository
    @Autowired private lateinit var springDataLotStockRepository: SpringDataLotStockRepository
    @Autowired private lateinit var springDataEventRepository: SpringDataEventRepository

    @AfterEach
    fun cleanUp() {
        springDataOrderRepository.deleteAll()
        springDataReservationRepository.deleteAll()
        springDataLotStockRepository.deleteAll()
        springDataEventRepository.deleteAll()
    }

    /** A published event with one lot of [quantity] tickets, on sale now. Publishing creates the stock (#19). */
    private fun aLotOnSale(quantity: Int): UUID {
        val now = Instant.now()
        val event = createEvent.create(aCreateEventCommand(startsAt = now.plus(Duration.ofDays(30))))
        val sector = addSector.addSector(anAddSectorCommand(eventId = event.id))
        val lot = addLot.addLot(
            anAddLotCommand(
                eventId = event.id,
                sectorId = sector.id,
                quantity = quantity,
                startsAt = now.minus(Duration.ofDays(1)),
                endsAt = now.plus(Duration.ofDays(10)),
            ),
        )
        publishEvent.publish(PublishEventCommand(event.id))
        return lot.id
    }

    private fun anOrderAwaitingPayment(lotId: UUID, quantity: Int): Order =
        createOrder.create(aCreateOrderCommand(items = listOf(anItem(lotId = lotId, quantity = quantity))))

    private fun available(lotId: UUID) = assertNotNull(lotStockRepository.findByLotId(lotId)).available

    private fun reservationStatus(orderId: UUID) =
        springDataReservationRepository.findAll().single { it.orderId == orderId }.status

    @Test
    fun `should save the order as paid and confirm its reservations`() {
        val lotId = aLotOnSale(quantity = 100)
        val order = anOrderAwaitingPayment(lotId, quantity = 3)

        payOrder.pay(order.id)

        assertEquals(Paid, assertNotNull(orderRepository.findById(order.id)).state)
        assertEquals(ReservationStatus.CONFIRMED, reservationStatus(order.id))
        assertEquals(97, available(lotId))
    }

    @Test
    fun `should save the order as cancelled and give its tickets back to the stock`() {
        val lotId = aLotOnSale(quantity = 100)
        val order = anOrderAwaitingPayment(lotId, quantity = 3)

        cancelOrder.cancel(order.id)

        assertEquals(Cancelled, assertNotNull(orderRepository.findById(order.id)).state)
        assertEquals(ReservationStatus.RELEASED, reservationStatus(order.id))
        assertEquals(100, available(lotId))
    }

    @Test
    fun `should keep the order awaiting payment when the reservations expired before the payment`() {
        val lotId = aLotOnSale(quantity = 100)
        val order = anOrderAwaitingPayment(lotId, quantity = 3)
        springDataReservationRepository.findAll()
            .filter { it.orderId == order.id }
            .forEach { springDataReservationRepository.save(it.apply { status = ReservationStatus.EXPIRED }) }

        assertFailsWith<PaymentTooLateException> { payOrder.pay(order.id) }

        assertEquals(AwaitingPayment, assertNotNull(orderRepository.findById(order.id)).state)
        assertEquals(ReservationStatus.EXPIRED, reservationStatus(order.id))
    }
}
