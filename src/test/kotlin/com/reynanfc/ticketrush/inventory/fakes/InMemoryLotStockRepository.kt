package com.reynanfc.ticketrush.inventory.fakes

import com.reynanfc.ticketrush.inventory.application.port.out.LotStockRepository
import com.reynanfc.ticketrush.inventory.domain.model.LotStock
import java.util.UUID

// Fake adapter for the LotStockRepository port: keeps stocks in memory, no database.
// Stores a copy, so a test only sees a change after save() (the issue #8 lesson).
class InMemoryLotStockRepository : LotStockRepository {

    private val stocks = mutableMapOf<UUID, LotStock>()

    // Test-only, not part of the port: the lots asked for a lock, in call order.
    val lockedLotIds = mutableListOf<UUID>()

    override fun save(stock: LotStock) {
        stocks[stock.lotId] = stock.copy()
    }

    override fun findByLotId(lotId: UUID): LotStock? = stocks[lotId]?.copy()

    override fun findByLotIdForReservation(lotId: UUID): LotStock? {
        lockedLotIds += lotId
        return stocks[lotId]?.copy()
    }

    private fun LotStock.copy() = LotStock.restore(lotId, sectorId, total, available)
}
