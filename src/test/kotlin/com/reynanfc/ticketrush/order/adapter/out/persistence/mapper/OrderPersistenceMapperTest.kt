package com.reynanfc.ticketrush.order.adapter.out.persistence.mapper

import com.reynanfc.ticketrush.order.domain.state.AwaitingPayment
import com.reynanfc.ticketrush.order.domain.state.OrderEvent
import com.reynanfc.ticketrush.order.domain.state.OrderState
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.aPlacedItem
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOrder
import com.reynanfc.ticketrush.order.fixtures.OrderFixtures.anOtherSectorItem
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Unit tests for [OrderPersistenceMapper], without a database:
 * - every [OrderState] goes to the status column and comes back as itself;
 * - the column holds the text the CHECK constraint of V4 expects;
 * - an unknown status is an error, never a guessed state;
 * - an order goes to the entity and back with the same data.
 *
 * Saving and loading through Postgres is tested in `JpaOrderRepositoryTest`.
 */
class OrderPersistenceMapperTest {

    /** `sealedSubclasses` picks up a new state automatically, so it cannot be forgotten here. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("allStates")
    fun `every state should survive the round trip through the status column`(state: OrderState) {
        val column = OrderPersistenceMapper.toColumn(state)

        assertEquals(state, OrderPersistenceMapper.toState(column))
    }

    @Test
    fun `should write the state in upper snake case`() {
        assertEquals("AWAITING_PAYMENT", OrderPersistenceMapper.toColumn(AwaitingPayment))
    }

    @Test
    fun `should fail on an unknown status`() {
        val exception = assertFailsWith<IllegalStateException> {
            OrderPersistenceMapper.toState("SHIPPED")
        }

        assertEquals("Unknown order status in the database: SHIPPED", exception.message)
    }

    /** The entity leaves with a null version (a new order); the database would fill it, so the test does. */
    @Test
    fun `should map an order to the entity and back`() {
        val order = anOrder(items = listOf(aPlacedItem(quantity = 2), anOtherSectorItem(quantity = 1)))
            .apply { apply(OrderEvent.StockReserved) }

        val entity = OrderPersistenceMapper.toEntity(order).apply { version = 3 }
        val restored = OrderPersistenceMapper.toDomain(entity)

        assertEquals("AWAITING_PAYMENT", entity.status)
        assertEquals(order.id, restored.id)
        assertEquals(order.userId, restored.userId)
        assertEquals(order.eventId, restored.eventId)
        assertEquals(order.items, restored.items)
        assertEquals(AwaitingPayment, restored.state)
        assertEquals(3, restored.version)
    }

    companion object {

        @JvmStatic
        fun allStates(): List<OrderState> = OrderState::class.sealedSubclasses.map { it.objectInstance!! }
    }
}
