package com.reynanfc.ticketrush.inventory.adapter.`in`.event

import com.reynanfc.ticketrush.TestcontainersConfiguration
import com.reynanfc.ticketrush.catalog.adapter.out.persistence.JpaEventRepository
import com.reynanfc.ticketrush.catalog.adapter.out.persistence.repository.SpringDataEventRepository
import com.reynanfc.ticketrush.catalog.application.port.`in`.command.PublishEventCommand
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.PublishEventUseCase
import com.reynanfc.ticketrush.catalog.domain.enums.EventStatus
import com.reynanfc.ticketrush.catalog.domain.model.Event
import com.reynanfc.ticketrush.catalog.fixtures.EventFixtures.anEvent
import com.reynanfc.ticketrush.catalog.fixtures.LotFixtures.aLot
import com.reynanfc.ticketrush.catalog.fixtures.SectorFixtures.aSector
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.JpaLotStockRepository
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository.SpringDataLotStockRepository
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository.SpringDataReservationRepository
import com.reynanfc.ticketrush.inventory.application.port.out.LotStockRepository
import com.reynanfc.ticketrush.inventory.domain.model.LotStock
import org.junit.jupiter.api.AfterEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

// End to end inside the monolith (#19): publishing an event in the catalog creates the stock in the inventory,
// through the integration event and the synchronous listener, all in the publish transaction (ADR 0003).
@SpringBootTest
@Import(TestcontainersConfiguration::class, CatalogEventPublishedListenerTest.SwitchConfiguration::class)
class CatalogEventPublishedListenerTest {

    @Autowired
    private lateinit var publishEvent: PublishEventUseCase

    @Autowired
    private lateinit var jpaEventRepository: JpaEventRepository

    @Autowired
    private lateinit var lotStockRepository: LotStockRepository

    @Autowired
    private lateinit var failingSwitch: FailingSwitchLotStockRepository

    @Autowired
    private lateinit var springDataEventRepository: SpringDataEventRepository

    @Autowired
    private lateinit var springDataLotStockRepository: SpringDataLotStockRepository

    @Autowired
    private lateinit var springDataReservationRepository: SpringDataReservationRepository

    @AfterEach
    fun cleanUp() {
        failingSwitch.failOnSave = false
        springDataReservationRepository.deleteAll()
        springDataLotStockRepository.deleteAll()
        springDataEventRepository.deleteAll()
    }

    // A DRAFT event with two sectors, one lot each, saved straight through the adapter.
    private fun aSavedPublishableEvent(): Event =
        anEvent()
            .apply {
                addSector(aSector(name = "Pista", lots = listOf(aLot(name = "Pista 1º lote", quantity = 100))))
                addSector(aSector(name = "Camarote", lots = listOf(aLot(name = "Camarote 1º lote", quantity = 50))))
            }
            .also { jpaEventRepository.save(it) }

    @Test
    fun `should create the stock of every lot when the event is published`() {
        val event = aSavedPublishableEvent()

        publishEvent.publish(PublishEventCommand(event.id))

        event.sectors.forEach { sector ->
            val lot = sector.lots.single()
            val stock = assertNotNull(lotStockRepository.findByLotId(lot.id), "no stock for lot ${lot.name}")
            assertEquals(sector.id, stock.sectorId)
            assertEquals(lot.quantity, stock.total)
            assertEquals(lot.quantity, stock.available)
        }
        assertEquals(2, springDataLotStockRepository.count())
    }

    @Test
    fun `should keep the event as draft when creating the stock fails`() {
        val event = aSavedPublishableEvent()
        failingSwitch.failOnSave = true

        assertFailsWith<IllegalStateException> {
            publishEvent.publish(PublishEventCommand(event.id))
        }

        assertEquals(EventStatus.DRAFT, assertNotNull(jpaEventRepository.findById(event.id)).status)
        assertEquals(0, springDataLotStockRepository.count())
    }

    // Test-only decorator of the LotStockRepository port: fails on save when the switch is on.
    class FailingSwitchLotStockRepository(private val delegate: LotStockRepository) : LotStockRepository {

        var failOnSave = false

        override fun save(stock: LotStock) {
            check(!failOnSave) { "Simulated failure while saving the stock of lot ${stock.lotId}" }
            delegate.save(stock)
        }

        override fun findByLotId(lotId: UUID): LotStock? = delegate.findByLotId(lotId)

        override fun findByLotIdForReservation(lotId: UUID): LotStock? = delegate.findByLotIdForReservation(lotId)
    }

    // @Primary: InventoryConfiguration receives the switch instead of the JPA adapter.
    @TestConfiguration(proxyBeanMethods = false)
    class SwitchConfiguration {

        @Bean
        @Primary
        fun failingSwitchLotStockRepository(jpaLotStockRepository: JpaLotStockRepository) =
            FailingSwitchLotStockRepository(jpaLotStockRepository)
    }
}
