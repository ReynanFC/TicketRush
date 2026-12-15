package com.reynanfc.ticketrush.order.domain.exception

/**
 * Base type for business rule violations in the order.
 *
 * Sealed: every subtype lives in this package, so a `when` over them is exhaustive.
 */
sealed class OrderException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
