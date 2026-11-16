package pt.ulisboa.tecnico.socialsoftware.ms.notification;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Event;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.EventSubscription;
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorErrorMessage;
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Reads the consumer aggregates of an {@link EventConsumer} type and their event subscriptions.
 */
@Component
public class SubscriberAggregateReader {

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional(readOnly = true)
    public Set<Integer> getAggregateIds(Class<? extends Aggregate> consumerType) {
        return new HashSet<>(entityManager
            .createQuery(
                "select distinct a.aggregateId from " + entityName(consumerType) + " a", Integer.class)
            .getResultList());
    }

    @Transactional(readOnly = true)
    public Set<EventSubscription> getEventSubscriptions(
        Class<? extends Aggregate> consumerType,
        Integer aggregateId,
        Class<? extends Event> eventType)
    {
        return entityManager
            .createQuery(
                        "select a from " + entityName(consumerType) + " a"
                                + " where a.aggregateId = :aggregateId and a.state = :state"
                                + " order by a.version desc nulls first", consumerType)
            .setParameter("aggregateId", aggregateId)
            .setParameter("state", Aggregate.AggregateState.ACTIVE)
            .setMaxResults(1)
            .getResultStream()
            .findFirst()
            .map(aggregate -> aggregate.getEventSubscriptionsByEventType(eventType.getSimpleName()))
            .orElse(Collections.emptySet());
    }

    private String entityName(Class<? extends Aggregate> consumerType) {
        try {
            return entityManager.getMetamodel().entity(consumerType).getName();
        }
        catch (IllegalArgumentException e) {
            throw new SimulatorException(SimulatorErrorMessage.EVENT_CONSUMER_NOT_MANAGED, consumerType.getName());
        }
    }
}
