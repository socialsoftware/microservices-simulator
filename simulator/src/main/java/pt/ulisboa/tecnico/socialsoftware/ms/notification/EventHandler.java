package pt.ulisboa.tecnico.socialsoftware.ms.notification;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a method on a {@code @Service} bean as the handler of one event type for the consumer
 * aggregate type named by the class's {@link EventConsumer}. The method must be declared as
 * {@code (Integer consumerAggregateId, SomeEvent event)}, where {@code SomeEvent} is a concrete
 * {@link pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Event} subtype.
 *
 * <p>The simulator polls, for every aggregate of the consumer type, the events of that type it
 * subscribes to, and invokes the method once per (aggregate, event).
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface EventHandler {}
