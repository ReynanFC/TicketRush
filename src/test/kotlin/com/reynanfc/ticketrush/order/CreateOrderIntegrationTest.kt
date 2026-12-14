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
import com.reynanfc.ticketrush.order.adapter.out.persistence.repository.SpringDataOrderRepository
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.CreateOrderUseCase
import com.reynanfc.ticketrush.order.application.port.out.OrderRepository
import com.reynanfc.ticketrush.order.domain.state.AwaitingPayment
import com.reynanfc.ticketrush.order.domain.state.Rejected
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
 * Integration tests for creating an order with the real beans over Postgres: the catalog's query, the inventory's
 * facade, the order's repository and real transactions. They prove that:
 * - a published lot with stock gives a saved AwaitingPayment order, with its tickets out of the stock;
 * - a lot without enough stock gives a saved REJECTED order, and the stock and reservations are untouched:
 *   the first transaction rolled back, and the second one recorded the rejection;
 * - a retry with the same Idempotency-Key (#39) returns the same order and holds nothing again. The race between two
 *   requests with the same key is in `OrderConcurrencyTest`.
 *
 * The lot's sales window is set around the real clock, because the beans use Clock.systemUTC().
 */
@SpringBootTest
@Import(TestcontainersConfiguration::class)
class CreateOrderIntegrationTest {

    @Autowired private lateinit var createOrder: CreateOrderUseCase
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

    private fun available(lotId: UUID) = assertNotNull(lotStockRepository.findByLotId(lotId)).available

    @Test
    fun `should save the order awaiting payment and take its tickets out of the stock`() {
        val lotId = aLotOnSale(quantity = 100)

        val order = createOrder.create(aCreateOrderCommand(items = listOf(anItem(lotId = lotId, quantity = 3))))

        assertEquals(AwaitingPayment, assertNotNull(orderRepository.findById(order.id)).state)
        assertEquals(97, available(lotId))
        assertEquals(1, springDataReservationRepository.count())
    }

    @Test
    fun `should save the order as rejected and leave the stock untouched when there are not enough tickets`() {
        val lotId = aLotOnSale(quantity = 2)

        val order = createOrder.create(aCreateOrderCommand(items = listOf(anItem(lotId = lotId, quantity = 3))))

        assertEquals(Rejected, assertNotNull(orderRepository.findById(order.id)).state)
        assertEquals(2, available(lotId))
        assertEquals(0, springDataReservationRepository.count())
    }

    @Test
    fun `should return the same order and hold the tickets once on a retry with the same key`() {
        val lotId = aLotOnSale(quantity = 100)
        val command = aCreateOrderCommand(items = listOf(anItem(lotId = lotId, quantity = 3)), idempotencyKey = UUID.randomUUID())

        val first = createOrder.create(command)
        val retry = createOrder.create(command)

        assertEquals(first.id, retry.id)
        assertEquals(1, springDataOrderRepository.count())
        assertEquals(97, available(lotId))
        assertEquals(1, springDataReservationRepository.count())
    }
}
