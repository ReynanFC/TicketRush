package com.reynanfc.ticketrush.order.domain.exception

class TooManyTicketsException(
    val requested: Int,
    val max: Int,
) : OrderException("An order can have at most $max tickets, but $requested were requested")
