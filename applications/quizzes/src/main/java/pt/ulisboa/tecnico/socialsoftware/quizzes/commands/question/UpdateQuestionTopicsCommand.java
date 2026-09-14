package pt.ulisboa.tecnico.socialsoftware.quizzes.commands.question;

import pt.ulisboa.tecnico.socialsoftware.ms.messaging.Command;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.question.aggregate.QuestionTopic;

import java.util.Set;

public class UpdateQuestionTopicsCommand extends Command {
    private Integer questionAggregateId;
    private Set<QuestionTopic> topics;

    public UpdateQuestionTopicsCommand(UnitOfWork unitOfWork, String serviceName, Integer questionAggregateId, Set<QuestionTopic> topics) {
        super(unitOfWork, serviceName, null);
        this.questionAggregateId = questionAggregateId;
        this.topics = topics;
    }

    public Integer getQuestionAggregateId() {
        return questionAggregateId;
    }

    public Set<QuestionTopic> getTopics() {
        return topics;
    }
}
