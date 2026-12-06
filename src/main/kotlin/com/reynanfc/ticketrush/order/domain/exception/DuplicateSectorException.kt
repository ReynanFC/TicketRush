package com.reynanfc.ticketrush.order.domain.exception

import java.util.UUID

class DuplicateSectorException(
    val sectorId: UUID,
) : OrderException("Sector $sectorId appears more than once in the order; sum the quantities in one item")
