package com.reynanfc.ticketrush.inventory.application.service

import com.reynanfc.ticketrush.inventory.application.port.`in`.command.CreateLotStocksCommand
import com.reynanfc.ticketrush.inventory.fakes.InMemoryLotStockRepository
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.OTHER_SECTOR_ID
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.SECTOR_ID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class CreateLotStocksServiceTest {

    // A new instance per test (JUnit lifecycle), so each test starts with an empty repository.
    private val lotStockRepository = InMemoryLotStockRepository()
    private val service = CreateLotStocksService(lotStockRepository)

    @Test
    fun `should create the stock of every lot with all tickets available`() {
        service.create(
            CreateLotStocksCommand(
                lots = listOf(
                    CreateLotStocksCommand.Lot(lotId = LOT_ID, sectorId = SECTOR_ID, total = 100),
                    CreateLotStocksCommand.Lot(lotId = OTHER_LOT_ID, sectorId = OTHER_SECTOR_ID, total = 50),
                ),
            ),
        )

        val stock = assertNotNull(lotStockRepository.findByLotId(LOT_ID))
        assertEquals(SECTOR_ID, stock.sectorId)
        assertEquals(100, stock.total)
        assertEquals(100, stock.available)

        val otherStock = assertNotNull(lotStockRepository.findByLotId(OTHER_LOT_ID))
        assertEquals(OTHER_SECTOR_ID, otherStock.sectorId)
        assertEquals(50, otherStock.total)
        assertEquals(50, otherStock.available)
    }
}
