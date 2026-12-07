package com.reynanfc.ticketrush.order.domain.exception

import java.util.UUID

/**
 * The lot exists but cannot be bought now: its event is not published, or now is outside the lot's sales window.
 * Nothing is reserved or saved. Not a REJECTED order: REJECTED is only for a lack of stock (ADR 0006).
 */
class LotNotOnSaleException(
    val lotId: UUID,
) : OrderException("Lot $lotId is not on sale")
