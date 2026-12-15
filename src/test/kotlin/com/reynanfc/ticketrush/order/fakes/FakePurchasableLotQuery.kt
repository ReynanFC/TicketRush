package com.reynanfc.ticketrush.order.fakes

import com.reynanfc.ticketrush.catalog.api.query.PurchasableLot
import com.reynanfc.ticketrush.catalog.api.query.PurchasableLotQuery
import java.util.UUID

/** Fake of the catalog's public query: answers from the lots the test added. */
class FakePurchasableLotQuery : PurchasableLotQuery {

    private val lots = mutableMapOf<UUID, PurchasableLot>()

    fun add(vararg lots: PurchasableLot) {
        lots.forEach { this.lots[it.lotId] = it }
    }

    override fun findLots(lotIds: Set<UUID>): List<PurchasableLot> = lotIds.mapNotNull { lots[it] }
}
