package pt.ulisboa.tecnico.socialsoftware.ms.messaging;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class CommandProcessor {

    private final CommandDispatcher dispatcher;

    @Autowired(required = false)
    private CommandHandlerDecorator decorator;

    public CommandProcessor(CommandDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public Object process(Command command) {
        if (decorator != null) {
            return decorator.handle(command, dispatcher::dispatch);
        }
        return dispatcher.dispatch(command);
    }
}