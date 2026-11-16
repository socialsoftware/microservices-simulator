package pt.ulisboa.tecnico.socialsoftware.ms.notification.jpa

import jakarta.persistence.Entity
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.EventSubscription

// Consumer aggregates persisted by SubscriberAggregateReaderTest. They live in their own
// package so the test's entity scan picks up only these (and the core entities), not the
// annotation-only consumers of EventHandlingFixtures.

/**
 * Mapped abstract consumer with one concrete subtype per transactional model, the usual shape of a
 * consumer aggregate (an abstract aggregate with saga and causal subtypes). Each row subscribes
 * to PingEvent and PongEvent from the aggregate whose id is in {@code subscribedTo}, so a test can
 * tell from the subscriptions which row the reader picked.
 */
@Entity
abstract class ReaderConsumer extends Aggregate {
    Integer subscribedTo

    ReaderConsumer() {}

    ReaderConsumer(Integer aggregateId, Long version, AggregateState state, Integer subscribedTo) {
        super(aggregateId)
        setVersion(version)
        setState(state)
        this.subscribedTo = subscribedTo
    }

    void verifyInvariants() {}

    Set<EventSubscription> getEventSubscriptions() {
        [new ReaderSubscription(subscribedTo, "PingEvent"),
         new ReaderSubscription(subscribedTo, "PongEvent")] as Set
    }
}

@Entity
class SagaReaderConsumer extends ReaderConsumer {
    SagaReaderConsumer() {}

    SagaReaderConsumer(Integer aggregateId, Long version, AggregateState state, Integer subscribedTo) {
        super(aggregateId, version, state, subscribedTo)
    }
}

@Entity
class CausalReaderConsumer extends ReaderConsumer {
    CausalReaderConsumer() {}

    CausalReaderConsumer(Integer aggregateId, Long version, AggregateState state, Integer subscribedTo) {
        super(aggregateId, version, state, subscribedTo)
    }
}

class ReaderSubscription extends EventSubscription {
    ReaderSubscription(Integer subscribedAggregateId, String eventType) {
        super(subscribedAggregateId, 0L, eventType)
    }
}
