package com.reynanfc.ticketrush.order.domain.exception

import java.util.UUID

class OrderNotFoundException(
    val orderId: UUID,
) : OrderException("Order $orderId not found")
