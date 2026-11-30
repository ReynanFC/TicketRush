package com.reynanfc.ticketrush.inventory.application.port.`in`.command

import java.util.UUID

// The lots that just went on sale. Each one becomes a LotStock with available == total (#19).
data class CreateLotStocksCommand(
    val lots: List<Lot>,
) {
    data class Lot(
        val lotId: UUID,
        val sectorId: UUID,
        val total: Int,
    )
}
