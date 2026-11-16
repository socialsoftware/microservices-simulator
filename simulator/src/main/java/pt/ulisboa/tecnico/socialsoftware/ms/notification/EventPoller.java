package pt.ulisboa.tecnico.socialsoftware.ms.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Event;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.EventSubscription;
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorErrorMessage;
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException;

import java.lang.reflect.InvocationTargetException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Delivers the new events of one type to the {@link EventHandler} of one consumer type.
 */
@Component
public class EventPoller {
    private static final Logger LOGGER = LoggerFactory.getLogger(EventPoller.class);

    private final EventHandlerRegistry registry;
    private final SubscriberAggregateReader reader;
    private final EventService eventService;

    private final Map<Class<? extends Aggregate>, Set<String>> handledEventNames = new ConcurrentHashMap<>();
    private final Set<String> warnedSubscriptions = ConcurrentHashMap.newKeySet();

    public EventPoller(EventHandlerRegistry registry, SubscriberAggregateReader reader, EventService eventService) {
        this.registry = registry;
        this.reader = reader;
        this.eventService = eventService;
    }

    // Not @Transactional, like EventApplicationService: each handler opens its own unit of work.
    public void poll(Class<? extends Aggregate> consumerType, Class<? extends Event> eventType) {
        EventHandlerKey key = new EventHandlerKey(consumerType, eventType);
        EventHandlerMethod handler = registry.getHandler(key);

        if (handler == null) {
            throw new SimulatorException(SimulatorErrorMessage.NO_HANDLER_FOUND_FOR_EVENT, key.toString());
        }

        for (Integer aggregateId : reader.getAggregateIds(consumerType)) {
            for (EventSubscription subscription : reader.getEventSubscriptions(consumerType, aggregateId)) {
                if (!subscription.getEventType().equals(eventType.getSimpleName())) {
                    warnIfUnhandled(consumerType, subscription.getEventType());
                    continue;
                }

                for (Event event : eventService.getSubscribedEvents(subscription, eventType)) {
                    LOGGER.info("{} {} handles {} from aggregate {} version {}",
                        consumerType.getSimpleName(),
                        aggregateId,
                        eventType.getSimpleName(),
                        event.getPublisherAggregateId(),
                        event.getPublisherAggregateVersion());
                    invoke(handler, aggregateId, event);
                }
            }
        }
    }

    private void warnIfUnhandled(Class<? extends Aggregate> consumerType, String eventName) {
        Set<String> handled = handledEventNames.computeIfAbsent(
            consumerType,
            type -> registry.getRegisteredKeys().stream()
                .filter(key -> key.consumerType() == type)
                .map(key -> key.eventType().getSimpleName())
                .collect(Collectors.toSet()));

        if (!handled.contains(eventName) && warnedSubscriptions.add(consumerType.getName() + "/" + eventName)) {
            LOGGER.warn("{} subscribes to {}, but no @EventHandler handles it for that consumer",
                consumerType.getSimpleName(),
                eventName);
        }
    }

    private void invoke(EventHandlerMethod handler, Integer aggregateId, Event event) {
        try {
            handler.method().invoke(handler.bean(), aggregateId, event);
        }
        catch (InvocationTargetException e) {
            // Unwrap the reflective wrapper so the handler's real exception propagates as-is.
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new RuntimeException(cause);
        }
        catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }
}
