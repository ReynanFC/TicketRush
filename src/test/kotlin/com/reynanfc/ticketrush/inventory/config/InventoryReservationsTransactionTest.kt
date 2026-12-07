package com.reynanfc.ticketrush.inventory.config

import com.reynanfc.ticketrush.TestcontainersConfiguration
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository.SpringDataLotStockRepository
import com.reynanfc.ticketrush.inventory.adapter.out.persistence.repository.SpringDataReservationRepository
import com.reynanfc.ticketrush.inventory.api.InventoryReservations
import com.reynanfc.ticketrush.inventory.api.StockUnavailableException
import com.reynanfc.ticketrush.inventory.application.port.out.LotStockRepository
import com.reynanfc.ticketrush.inventory.domain.enums.ReservationStatus
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.aLotStock
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.ORDER_ID
import org.junit.jupiter.api.AfterEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.transaction.UnexpectedRollbackException
import org.springframework.transaction.support.TransactionTemplate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

/**
 * Integration tests for the transaction boundary of [InventoryReservations], the real beans over Postgres.
 *
 * The order (#34) will call the facade inside its own transaction. These tests play that caller with a
 * TransactionTemplate and prove that:
 * - the facade joins the caller's transaction: if the caller fails afterwards, the reservation is undone too;
 * - a release commits with the caller and gives the tickets back;
 * - a failed reservation leaves the caller's transaction rollback-only, even if the caller catches the exception.
 *   This is the trap #34 has to design around.
 */
@SpringBootTest
@Import(TestcontainersConfiguration::class)
class InventoryReservationsTransactionTest {

    @Autowired
    private lateinit var inventoryReservations: InventoryReservations

    @Autowired
    private lateinit var lotStockRepository: LotStockRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var springDataLotStockRepository: SpringDataLotStockRepository

    @Autowired
    private lateinit var springDataReservationRepository: SpringDataReservationRepository

    @AfterEach
    fun cleanUp() {
        springDataReservationRepository.deleteAll()
        springDataLotStockRepository.deleteAll()
    }

    private fun available() = assertNotNull(lotStockRepository.findByLotId(LOT_ID)).available

    @Test
    fun `should undo the reservation when the caller fails afterwards`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100))

        assertFailsWith<IllegalStateException> {
            transactionTemplate.executeWithoutResult {
                inventoryReservations.reserve(ORDER_ID, listOf(InventoryReservations.Item(LOT_ID, 3)))
                error("the order failed after reserving")
            }
        }

        assertEquals(100, available())
        assertEquals(0, springDataReservationRepository.count())
    }

    @Test
    fun `should commit a release together with the caller`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100))
        transactionTemplate.executeWithoutResult {
            inventoryReservations.reserve(ORDER_ID, listOf(InventoryReservations.Item(LOT_ID, 3)))
        }

        transactionTemplate.executeWithoutResult { inventoryReservations.release(ORDER_ID) }

        assertEquals(100, available())
        assertEquals(ReservationStatus.RELEASED, springDataReservationRepository.findAll().single().status)
    }

    @Test
    fun `should leave the caller's transaction rollback-only after a failed reservation`() {
        lotStockRepository.save(aLotStock(lotId = LOT_ID, total = 100, available = 2))

        assertFailsWith<UnexpectedRollbackException> {
            transactionTemplate.executeWithoutResult {
                try {
                    inventoryReservations.reserve(ORDER_ID, listOf(InventoryReservations.Item(LOT_ID, 3)))
                } catch (e: StockUnavailableException) {
                    // The caller "handles" it and tries to commit: the transaction was already marked rollback-only.
                }
            }
        }
    }
}
