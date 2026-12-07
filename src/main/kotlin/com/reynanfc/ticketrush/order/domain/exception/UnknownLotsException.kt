package com.reynanfc.ticketrush.order.domain.exception

import java.util.UUID

/** The buyer asked for lots the catalog does not know. Nothing is reserved or saved. */
class UnknownLotsException(
    val lotIds: Set<UUID>,
) : OrderException("Lots not found in the catalog: $lotIds")
