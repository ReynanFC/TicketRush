package com.reynanfc.ticketrush.inventory.fixtures.web

import com.reynanfc.ticketrush.inventory.adapter.`in`.web.dto.request.ReservationItemRequestDTO
import com.reynanfc.ticketrush.inventory.adapter.`in`.web.dto.request.ReserveTicketsRequestDTO
import com.reynanfc.ticketrush.inventory.fixtures.LotStockFixtures.LOT_ID
import com.reynanfc.ticketrush.inventory.fixtures.ReservationFixtures.ORDER_ID
import java.util.UUID

object ReserveTicketsRequestDTOFixtures {

    fun aReserveTicketsRequest(
        orderId: UUID = ORDER_ID,
        items: List<ReservationItemRequestDTO> = listOf(anItem()),
    ) = ReserveTicketsRequestDTO(orderId = orderId, items = items)

    fun anItem(
        lotId: UUID = LOT_ID,
        quantity: Int = 2,
    ) = ReservationItemRequestDTO(lotId = lotId, quantity = quantity)
}
