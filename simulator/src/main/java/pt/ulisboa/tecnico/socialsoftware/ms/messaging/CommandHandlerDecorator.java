package pt.ulisboa.tecnico.socialsoftware.ms.messaging;

import java.util.function.Function;

public interface CommandHandlerDecorator {
    Object handle(Command command, Function<Command, Object> handleCommandCallback);
}
