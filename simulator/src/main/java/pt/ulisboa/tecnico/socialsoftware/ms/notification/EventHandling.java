package pt.ulisboa.tecnico.socialsoftware.ms.notification;

/**
 * Marker interface for event handling beans.
 * Implementations are auto-discovered by the EnableDisableEventsController
 * to start/stop scheduled event processing.
 *
 * @deprecated polling is scheduled by {@link EventPollingScheduler}.
 */
@Deprecated(forRemoval = true)
public interface EventHandling {
}
