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
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.ExpireDueReservationsUseCase
import com.reynanfc.ticketrush.inventory.application.port.out.LotStockRepository
import com.reynanfc.ticketrush.inventory.domain.enums.ReservationStatus
import com.reynanfc.ticketrush.order.adapter.out.persistence.repository.SpringDataOrderRepository
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CreateOrderUseCase
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.PayOrderUseCase
import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.domain.model.Order
import com.reynanfc.ticketrush.order.domain.state.AwaitingPayment
import com.reynanfc.ticketrush.order.domain.state.Expired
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
import kotlin.test.assertNotNull

/**
 * Integration tests for the 10-minute expiration with the real beans over Postgres. They prove that:
 * - one sweep expires the due reservations, gives the tickets back and, after it commits, the order's listener
 *   saves the order Expired in its own transaction (REQUIRES_NEW): if it joined the finished one, nothing would be saved;
 * - a reservation not yet due, and a paid order, are left alone.
 *
 * The scheduler is off, so the sweep runs only when a test calls it. Instead of a fake clock, the test moves
 * `expires_at` into the past straight in the table.
 */
@SpringBootTest(properties = ["ticketrush.inventory.expiration.enabled=false"])
@Import(TestcontainersConfiguration::class)
class OrderExpirationIntegrationTest {

    @Autowired private lateinit var createOrder: CreateOrderUseCase
    @Autowired private lateinit var payOrder: PayOrderUseCase
    @Autowired private lateinit var expireDueReservations: ExpireDueReservationsUseCase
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

    /** Pretends the 10 minutes are over for [orderId]. */
    private fun makeDue(orderId: UUID) {
        springDataReservationRepository.findAll()
            .filter { it.orderId == orderId }
            .forEach { springDataReservationRepository.save(it.apply { expiresAt = Instant.now().minusSeconds(1) }) }
    }

    private fun available(lotId: UUID) = assertNotNull(lotStockRepository.findByLotId(lotId)).available

    private fun reservationStatus(orderId: UUID) =
        springDataReservationRepository.findAll().single { it.orderId == orderId }.status

    private fun orderState(orderId: UUID) = assertNotNull(orderRepository.findById(orderId)).state

    @Test
    fun `should expire the reservation, give the tickets back and save the order as expired`() {
        val lotId = aLotOnSale(quantity = 100)
        val order = anOrderAwaitingPayment(lotId, quantity = 3)
        makeDue(order.id)

        val expired = expireDueReservations.expireDue()

        assertEquals(1, expired)
        assertEquals(ReservationStatus.EXPIRED, reservationStatus(order.id))
        assertEquals(100, available(lotId))
        assertEquals(Expired, orderState(order.id))
    }

    @Test
    fun `should leave an order whose reservation is not due yet`() {
        val lotId = aLotOnSale(quantity = 100)
        val order = anOrderAwaitingPayment(lotId, quantity = 3)

        val expired = expireDueReservations.expireDue()

        assertEquals(0, expired)
        assertEquals(97, available(lotId))
        assertEquals(AwaitingPayment, orderState(order.id))
    }

    /** Paid one second before the sweep: the reservation is CONFIRMED, so the sale stands (ADR 0006). */
    @Test
    fun `should leave a paid order paid even after its time ran out`() {
        val lotId = aLotOnSale(quantity = 100)
        val order = anOrderAwaitingPayment(lotId, quantity = 3)
        payOrder.pay(order.id)
        makeDue(order.id)

        val expired = expireDueReservations.expireDue()

        assertEquals(0, expired)
        assertEquals(ReservationStatus.CONFIRMED, reservationStatus(order.id))
        assertEquals(97, available(lotId))
        assertEquals(Paid, orderState(order.id))
    }
}
