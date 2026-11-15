package pt.ulisboa.tecnico.socialsoftware.ms.notification;

import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Event;

public record EventHandlerKey(Class<? extends Aggregate> consumerType, Class<? extends Event> eventType) {

    @Override
    public String toString() {
        return consumerType.getSimpleName() + "/" + eventType.getSimpleName();
    }
}
