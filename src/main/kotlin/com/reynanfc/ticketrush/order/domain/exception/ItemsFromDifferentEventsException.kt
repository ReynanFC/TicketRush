package com.reynanfc.ticketrush.order.domain.exception

import java.util.UUID

class ItemsFromDifferentEventsException(
    val eventIds: Set<UUID>,
) : OrderException("All tickets of an order must be from the same event, but got $eventIds")
