package com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence

import com.reynanfc.ticketrush.shared.messaging.MessageEnvelope
import com.reynanfc.ticketrush.shared.messaging.OutboxWriter
import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.entity.OutboxEntity
import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.repository.SpringDataOutboxRepository
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.json.JsonMapper

/** Output adapter: implements [OutboxWriter] with JPA. The envelope is serialized once, here, and stored as is. */
@Repository
class JpaOutboxWriter(
    private val springDataRepository: SpringDataOutboxRepository,
    private val jsonMapper: JsonMapper,
) : OutboxWriter {

    @Transactional(propagation = Propagation.MANDATORY)
    override fun write(
        envelope: MessageEnvelope<*>,
        aggregateType: String,
        aggregateId: String,
        exchange: String,
        routingKey: String,
    ) {
        val entity = OutboxEntity(
            id = envelope.messageId,
            aggregateType = aggregateType,
            aggregateId = aggregateId,
            exchange = exchange,
            routingKey = routingKey,
            payload = jsonMapper.writeValueAsString(envelope),
            createdAt = envelope.occurredAt,
        )
        springDataRepository.save(entity)
    }
}
