package com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.repository

import com.reynanfc.ticketrush.shared.messaging.adapter.out.persistence.entity.OutboxEntity
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

/** Spring Data's repository, used only inside this adapter. The SKIP LOCKED query for the relay comes in #58. */
interface SpringDataOutboxRepository : JpaRepository<OutboxEntity, UUID>
