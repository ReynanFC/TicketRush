package com.reynanfc.ticketrush.catalog.api.query

import java.util.UUID

/**
 * Query the catalog offers to the other modules (ADR 0006, section 4). The order calls it in process,
 * inside its own transaction. How it crosses the network in step 6 (an HTTP call, or a local copy in the order
 * fed by catalog events) is still open: MODELAGEM.md has no order → catalog arrow yet.
 *
 * Other modules import only this package (and `catalog.api.event`), never the catalog's internals (ADR 0003).
 */
interface PurchasableLotQuery {

    /**
     * The lots of [lotIds] that exist, in any order. A lot that does not exist is simply absent from the result:
     * the caller compares what it asked for with what came back.
     */
    fun findLots(lotIds: Set<UUID>): List<PurchasableLot>
}
