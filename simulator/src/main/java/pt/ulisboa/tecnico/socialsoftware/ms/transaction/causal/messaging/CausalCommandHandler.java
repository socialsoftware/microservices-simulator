package pt.ulisboa.tecnico.socialsoftware.ms.transaction.causal.messaging;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.Command;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandDispatcher;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandHandlerDecorator;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.causal.unitOfWork.CausalUnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.causal.unitOfWork.command.AbortCausalCommand;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.causal.unitOfWork.command.CommitCausalCommand;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.causal.unitOfWork.command.GetConcurrentAggregateCommand;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.causal.unitOfWork.command.PrepareCausalCommand;

import java.util.logging.Logger;

@Component
@Profile("tcc")
public class CausalCommandHandler implements CommandHandlerDecorator {
    private static final Logger logger = Logger.getLogger(CausalCommandHandler.class.getName());

    @SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
    @Autowired
    private CausalUnitOfWorkService causalUnitOfWorkService;

    @Autowired
    private CommandDispatcher dispatcher;

    @Override
    public Object handle(Command command) {
        return switch (command) {
            case CommitCausalCommand commitCausalCommand -> handleCommitCausal(commitCausalCommand);
            case PrepareCausalCommand prepareCausalCommand -> handlePrepareCausal(prepareCausalCommand);
            case AbortCausalCommand abortCausalCommand -> handleAbortCausal(abortCausalCommand);
            case GetConcurrentAggregateCommand getConcurrentAggregateCommand ->
                    handleGetConcurrentAggregate(getConcurrentAggregateCommand);
            case CausalCommand causalCommand -> dispatcher.dispatch(causalCommand.getPayload());
            default -> dispatcher.dispatch(command);
        };
    }

    private Object handleCommitCausal(CommitCausalCommand command) {
        logger.info("Committing causal for aggregate: " + command.getRootAggregateId());
        causalUnitOfWorkService.commitCausal(command.getAggregate());
        return null;
    }

    private Object handlePrepareCausal(PrepareCausalCommand command) {
        logger.info("Preparing causal for aggregate: " + command.getRootAggregateId());
        causalUnitOfWorkService.prepareCausal(command.getAggregate());
        return null;
    }

    private Object handleAbortCausal(AbortCausalCommand command) {
        logger.info("Aborting causal for aggregate: " + command.getRootAggregateId());
        causalUnitOfWorkService.abortCausal(command.getRootAggregateId());
        return null;
    }

    private Object handleGetConcurrentAggregate(GetConcurrentAggregateCommand command) {
        return causalUnitOfWorkService.getConcurrentAggregate(
                command.getRootAggregateId(),
                command.getVersion(),
                command.getAggregateType());
    }
}
