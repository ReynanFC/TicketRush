package com.reynanfc.ticketrush.inventory.application.service

import com.reynanfc.ticketrush.inventory.application.port.`in`.command.CreateLotStocksCommand
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.CreateLotStocksUseCase
import com.reynanfc.ticketrush.inventory.application.port.out.LotStockRepository
import com.reynanfc.ticketrush.inventory.domain.model.LotStock
import org.slf4j.LoggerFactory

class CreateLotStocksService(
    private val lotStockRepository: LotStockRepository,
) : CreateLotStocksUseCase {

    override fun create(command: CreateLotStocksCommand) {
        log.debug("Creating lot stocks: lots={}", command.lots)

        command.lots.forEach { lot ->
            val stock = LotStock(
                lotId = lot.lotId,
                sectorId = lot.sectorId,
                total = lot.total,
            )
            lotStockRepository.save(stock)

            log.info("Lot stock created: lotId={}, sectorId={}, total={}", stock.lotId, stock.sectorId, stock.total)
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(CreateLotStocksService::class.java)
    }
}
