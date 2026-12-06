package com.reynanfc.ticketrush.inventory.adapter.`in`.event

import com.reynanfc.ticketrush.catalog.api.event.CatalogEventPublished
import com.reynanfc.ticketrush.inventory.application.port.`in`.command.CreateLotStocksCommand
import com.reynanfc.ticketrush.inventory.application.port.`in`.usecase.CreateLotStocksUseCase
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

// Input adapter: like a controller, but the "request" is the catalog's integration event.
// @EventListener is synchronous: it runs inside the publish transaction, so a failure here rolls the publish back (ADR 0003).
@Component
class CatalogEventPublishedListener(
    private val createLotStocksUseCase: CreateLotStocksUseCase,
) {

    @EventListener
    fun on(event: CatalogEventPublished) {
        val command = CreateLotStocksCommand(
            lots = event.lots.map { lot ->
                CreateLotStocksCommand.Lot(
                    lotId = lot.lotId,
                    sectorId = lot.sectorId,
                    total = lot.quantity
                )
            }
        )

        createLotStocksUseCase.create(command)
    }
}
