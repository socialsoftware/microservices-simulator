package pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.messaging;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.Command;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandDispatcher;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandHandlerDecorator;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.unitOfWork.SagaUnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.unitOfWork.SagaUnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.unitOfWork.command.AbortSagaCommand;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.unitOfWork.command.CommitSagaCommand;

import java.util.logging.Logger;

@Component
@Profile("sagas")
public class SagaCommandHandler implements CommandHandlerDecorator {
    private static final Logger logger = Logger.getLogger(SagaCommandHandler.class.getName());

    @SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
    @Autowired
    private SagaUnitOfWorkService sagaUnitOfWorkService;

    @Autowired
    private CommandDispatcher dispatcher;

    @Override
    public Object handle(Command command) {
        if (command instanceof SagaCommand sagaCommand) {
            if (sagaCommand.getForbiddenStates() != null && !sagaCommand.getForbiddenStates().isEmpty()) {
                sagaUnitOfWorkService.verifySagaState(sagaCommand.getRootAggregateId(), sagaCommand.getForbiddenStates());
            }
        }

        Object returnObject = switch (command) {
            case CommitSagaCommand commitSagaCommand -> handleCommitSaga(commitSagaCommand);
            case AbortSagaCommand abortSagaCommand -> handleAbortSaga(abortSagaCommand);
            case SagaCommand sagaCommand -> dispatcher.dispatch(sagaCommand.getPayload());
            default -> dispatcher.dispatch(command);
        };

        if (command instanceof SagaCommand sagaCommand && sagaCommand.getSemanticLock() != null) {
            sagaUnitOfWorkService.registerSagaState(
                    sagaCommand.getRootAggregateId(),
                    sagaCommand.getSemanticLock(),
                    (SagaUnitOfWork) sagaCommand.getUnitOfWork());
        }

        return returnObject;
    }

    private Object handleCommitSaga(CommitSagaCommand command) {
        logger.info("Committing saga for aggregate: " + command.getAggregateId());
        sagaUnitOfWorkService.commitAggregate(command.getAggregateId());
        return null;
    }

    private Object handleAbortSaga(AbortSagaCommand command) {
        logger.info("Aborting saga for aggregate: " + command.getAggregateId());
        sagaUnitOfWorkService.abortAggregate(command.getAggregateId(), command.getPreviousState());
        return null;
    }
}
