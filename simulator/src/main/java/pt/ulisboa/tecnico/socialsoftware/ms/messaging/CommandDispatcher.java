package pt.ulisboa.tecnico.socialsoftware.ms.messaging;

import org.springframework.stereotype.Component;
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorErrorMessage;
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException;

import java.lang.reflect.InvocationTargetException;

@Component
public class CommandDispatcher {

    private final CommandHandlerRegistry registry;

    public CommandDispatcher(CommandHandlerRegistry registry) {
        this.registry = registry;
    }

    public Object dispatch(Command command) {
        /*
         * A bare Command carries no domain operation: saga compensations send one purely so the
         * decorator can release the semantic lock. There is nothing to dispatch, so it resolves
         * to null. Any Command *subclass* without a handler is still an error — the old handler
         * classes swallowed those in a default branch, which is what let typos reach production.
         */
        if (command.getClass() == Command.class) {
            return null;
        }

        HandlerMethod handler = registry.getHandler(command.getClass());

        if (handler == null) {
            throw new SimulatorException(SimulatorErrorMessage.NO_HANDLER_FOUND_FOR_COMMAND, command.getClass().getSimpleName());
        }

        try {
            return handler.method().invoke(handler.bean(), command);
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
