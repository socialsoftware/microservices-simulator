package pt.ulisboa.tecnico.socialsoftware.ms.aggregate;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventService;

import java.util.List;
import java.util.Set;

/**
 * @deprecated replaced by {@link pt.ulisboa.tecnico.socialsoftware.ms.notification.EventPoller}.
 */
@Deprecated(forRemoval = true)
@Service
public class EventApplicationService {
    @Autowired
    private EventService eventService;

    // It is not transactional to allow the concurrent execution of events
    public void handleSubscribedEvent(Class<? extends Event> eventClass, EventHandler eventHandler) {
        Set<Integer> aggregateIds = eventHandler.getAggregateIds();
        for (Integer subscriberAggregateId : aggregateIds) {
            Set<EventSubscription> eventSubscriptions = eventHandler.getEventSubscriptions(subscriberAggregateId, eventClass);

            for (EventSubscription eventSubscription: eventSubscriptions) {
                List<? extends Event> eventsToProcess = eventService.getSubscribedEvents(eventSubscription, eventClass);
                for (Event eventToProcess : eventsToProcess) {
                    eventHandler.handleEvent(subscriberAggregateId, eventToProcess);
                }
            }
        }
    }
}
