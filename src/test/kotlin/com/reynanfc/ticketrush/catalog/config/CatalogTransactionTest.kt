package com.reynanfc.ticketrush.catalog.config

import com.reynanfc.ticketrush.TestcontainersConfiguration
import com.reynanfc.ticketrush.catalog.adapter.out.persistence.JpaEventRepository
import com.reynanfc.ticketrush.catalog.adapter.out.persistence.repository.SpringDataEventRepository
import com.reynanfc.ticketrush.catalog.application.port.`in`.command.PublishEventCommand
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.AddLotUseCase
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.AddSectorUseCase
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.CreateEventUseCase
import com.reynanfc.ticketrush.catalog.application.port.`in`.usecase.PublishEventUseCase
import com.reynanfc.ticketrush.catalog.application.port.out.EventRepository
import com.reynanfc.ticketrush.catalog.domain.model.Event
import com.reynanfc.ticketrush.catalog.fixtures.AddLotCommandFixtures.anAddLotCommand
import com.reynanfc.ticketrush.catalog.fixtures.AddSectorCommandFixtures.anAddSectorCommand
import com.reynanfc.ticketrush.catalog.fixtures.CreateEventCommandFixtures.aCreateEventCommand
import com.reynanfc.ticketrush.catalog.fixtures.EventFixtures.anEvent
import com.reynanfc.ticketrush.catalog.fixtures.LotFixtures.aLot
import com.reynanfc.ticketrush.catalog.fixtures.SectorFixtures.aSector
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

// Checks the transaction boundary of the real catalog beans, wired by CatalogConfiguration (#18).
// A spy sits between the services and the JPA adapter and notes whether a transaction was already open
// when the service called the port. The adapter's own @Transactional has not run yet at that point,
// so "open" can only mean the use case opened it: findById and save then share one transaction.
@SpringBootTest
@Import(TestcontainersConfiguration::class, CatalogTransactionTest.SpyConfiguration::class)
class CatalogTransactionTest {

    @Autowired
    private lateinit var createEvent: CreateEventUseCase

    @Autowired
    private lateinit var addSector: AddSectorUseCase

    @Autowired
    private lateinit var addLot: AddLotUseCase

    @Autowired
    private lateinit var publishEvent: PublishEventUseCase

    // Saves test data straight through the adapter, so the spy only sees the use case under test.
    @Autowired
    private lateinit var jpaEventRepository: JpaEventRepository

    @Autowired
    private lateinit var spy: TransactionSpyEventRepository

    @Autowired
    private lateinit var springDataEventRepository: SpringDataEventRepository

    @BeforeEach
    fun resetSpy() {
        spy.calls.clear()
    }

    @AfterEach
    fun cleanUp() {
        springDataEventRepository.deleteAll()
    }

    private fun assertEveryCallInTransaction(expectedMethods: List<String>) {
        assertEquals(expectedMethods, spy.calls.map { it.method })
        assertEquals(
            emptyList(),
            spy.calls.filterNot { it.inTransaction }.map { it.method },
            "port calls made outside the use case transaction",
        )
    }

    @Test
    fun `should create an event inside a transaction`() {
        createEvent.create(aCreateEventCommand())

        assertEveryCallInTransaction(listOf("save"))
    }

    @Test
    fun `should add a sector with findById and save in one transaction`() {
        val event = anEvent().also { jpaEventRepository.save(it) }

        addSector.addSector(anAddSectorCommand(event.id))

        assertEveryCallInTransaction(listOf("findById", "save"))
    }

    @Test
    fun `should add a lot with findById and save in one transaction`() {
        val event = anEvent().apply { addSector(aSector(name = "Pista")) }.also { jpaEventRepository.save(it) }

        addLot.addLot(anAddLotCommand(event.id, event.sectors.single().id))

        assertEveryCallInTransaction(listOf("findById", "save"))
    }

    @Test
    fun `should publish an event with findById and save in one transaction`() {
        val event = anEvent().apply { addSector(aSector(name = "Pista", lots = listOf(aLot()))) }
            .also { jpaEventRepository.save(it) }

        publishEvent.publish(PublishEventCommand(event.id))

        assertEveryCallInTransaction(listOf("findById", "save"))
    }

    data class PortCall(val method: String, val inTransaction: Boolean)

    // Test-only decorator of the EventRepository port.
    class TransactionSpyEventRepository(private val delegate: EventRepository) : EventRepository {

        val calls = mutableListOf<PortCall>()

        override fun save(event: Event) {
            calls += PortCall("save", TransactionSynchronizationManager.isActualTransactionActive())
            delegate.save(event)
        }

        override fun findById(id: UUID): Event? {
            calls += PortCall("findById", TransactionSynchronizationManager.isActualTransactionActive())
            return delegate.findById(id)
        }

        override fun findByLotIds(lotIds: Set<UUID>): List<Event> {
            calls += PortCall("findByLotIds", TransactionSynchronizationManager.isActualTransactionActive())
            return delegate.findByLotIds(lotIds)
        }
    }

    // @Primary: CatalogConfiguration receives the spy instead of the JPA adapter.
    @TestConfiguration(proxyBeanMethods = false)
    class SpyConfiguration {

        @Bean
        @Primary
        fun transactionSpyEventRepository(jpaEventRepository: JpaEventRepository) =
            TransactionSpyEventRepository(jpaEventRepository)
    }
}
