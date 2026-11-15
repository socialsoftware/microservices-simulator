package pt.ulisboa.tecnico.socialsoftware.ms.notification;

import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Names the consumer aggregate type served by every {@link EventHandler} method of the annotated
 * class: the handlers react to events that aggregates of this type subscribe to.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface EventConsumer {
    Class<? extends Aggregate> value();
}
