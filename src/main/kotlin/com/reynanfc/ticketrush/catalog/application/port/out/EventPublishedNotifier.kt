package com.reynanfc.ticketrush.catalog.application.port.out

import com.reynanfc.ticketrush.catalog.domain.model.Event

// Output port: tells the rest of the system that an event went on sale.
// The core only says "it was published"; who listens and how (Spring event today, outbox in step 5) is the adapter's job.
interface EventPublishedNotifier {

    fun notifyPublished(event: Event)
}
