package pt.ulisboa.tecnico.socialsoftware.quizzes.commands.question;

import pt.ulisboa.tecnico.socialsoftware.ms.messaging.Command;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;

public class RemoveQuestionCommand extends Command {
    private Integer questionAggregateId;

    public RemoveQuestionCommand(UnitOfWork unitOfWork, String serviceName, Integer questionAggregateId) {
        super(unitOfWork, serviceName, questionAggregateId);
        this.questionAggregateId = questionAggregateId;
    }

    public Integer getQuestionAggregateId() {
        return questionAggregateId;
    }
}
