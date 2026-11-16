package pt.ulisboa.tecnico.socialsoftware.ms.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;

/**
 * Polls every registered {@link EventHandler} on a fixed delay, one task per consumer/event pair.
 */
@Component
@EnableScheduling
public class EventPollingScheduler implements SmartLifecycle {
    private static final Logger LOGGER = LoggerFactory.getLogger(EventPollingScheduler.class);
    private static final Duration POLLING_DELAY = Duration.ofSeconds(1);

    private final EventHandlerRegistry registry;
    private final EventPoller poller;
    private final TaskScheduler taskScheduler;

    private final Map<EventHandlerKey, ScheduledFuture<?>> tasks = new HashMap<>();
    private boolean running;

    public EventPollingScheduler(EventHandlerRegistry registry, EventPoller poller, TaskScheduler taskScheduler) {
        this.registry = registry;
        this.poller = poller;
        this.taskScheduler = taskScheduler;
    }

    @Override
    public synchronized void start() {
        for (EventHandlerKey key : registry.getRegisteredKeys()) {
            ScheduledFuture<?> task = tasks.get(key);
            if (task == null || task.isDone()) {
                tasks.put(key, taskScheduler.scheduleWithFixedDelay(() -> pollQuietly(key), POLLING_DELAY));
            }
        }
        running = true;
        LOGGER.info("Polling {} event handlers every {} ms", tasks.size(), POLLING_DELAY.toMillis());
    }

    @Override
    public synchronized void stop() {
        tasks.values().forEach(task -> task.cancel(false));
        tasks.clear();
        running = false;
    }

    @Override
    public synchronized boolean isRunning() {
        return running;
    }

    // Like Spring's @Scheduled: log and keep the task, so the next tick still runs.
    private void pollQuietly(EventHandlerKey key) {
        try {
            poller.poll(key.consumerType(), key.eventType());
        }
        catch (Exception e) {
            LOGGER.error("Polling {} failed", key, e);
        }
    }
}
