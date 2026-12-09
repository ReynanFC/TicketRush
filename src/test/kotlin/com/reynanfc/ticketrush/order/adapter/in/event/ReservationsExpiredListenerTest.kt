package com.reynanfc.ticketrush.order.adapter.`in`.event

import com.reynanfc.ticketrush.inventory.api.event.ReservationsExpired
import com.reynanfc.ticketrush.order.application.port.`in`.usecase.ExpireOrderUseCase
import com.reynanfc.ticketrush.order.domain.exception.ConcurrentOrderUpdateException
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Unit tests for [ReservationsExpiredListener], with a fake use case that fails the first calls on purpose.
 *
 * The listener retries once on a conflict (#37): the buyer cancelled or paid while the sweep committed, so the first
 * attempt saved over a stale copy. The second attempt reads the order again, in a new transaction, and the state
 * machine ignores the expiration. Without the retry, Spring would log the conflict as an ERROR after the commit.
 */
class ReservationsExpiredListenerTest {

    private val orderId = UUID.randomUUID()

    /** Fails the first [conflicts] calls with a conflict, then succeeds. Counts every call. */
    private class FlakyExpireOrderUseCase(private val conflicts: Int) : ExpireOrderUseCase {
        var calls = 0
            private set

        override fun expire(orderId: UUID) {
            calls++
            if (calls <= conflicts) throw ConcurrentOrderUpdateException(orderId)
        }
    }

    @Test
    fun `should expire the order once when there is no conflict`() {
        val useCase = FlakyExpireOrderUseCase(conflicts = 0)

        ReservationsExpiredListener(useCase).on(ReservationsExpired(orderId))

        assertEquals(1, useCase.calls)
    }

    @Test
    fun `should try again once after a conflict`() {
        val useCase = FlakyExpireOrderUseCase(conflicts = 1)

        ReservationsExpiredListener(useCase).on(ReservationsExpired(orderId))

        assertEquals(2, useCase.calls)
    }

    /** Two conflicts in a row is not a race anymore: something is wrong, so it must show up. */
    @Test
    fun `should give up after the second conflict`() {
        val useCase = FlakyExpireOrderUseCase(conflicts = 2)

        assertFailsWith<ConcurrentOrderUpdateException> {
            ReservationsExpiredListener(useCase).on(ReservationsExpired(orderId))
        }

        assertEquals(2, useCase.calls)
    }
}
