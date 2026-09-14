package pt.ulisboa.tecnico.socialsoftware.ms.messaging;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class CommandProcessor {

    private final CommandDispatcher dispatcher;

    /*
     * The decorator (e.g. SagaCommandHandler) reaches the unit of work service, which reaches 
     * the version service, which reaches the command gateway and causes a circular
     *  dependency. Having an object provider lazily provides this dependency.
     */
    private final ObjectProvider<CommandHandlerDecorator> decoratorProvider;

    public CommandProcessor(CommandDispatcher dispatcher, ObjectProvider<CommandHandlerDecorator> decoratorProvider) {
        this.dispatcher = dispatcher;
        this.decoratorProvider = decoratorProvider;
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public Object process(Command command) {
        CommandHandlerDecorator decorator = decoratorProvider.getIfAvailable();
        if (decorator != null) {
            return decorator.handle(command, dispatcher::dispatch);
        }
        return dispatcher.dispatch(command);
    }
}