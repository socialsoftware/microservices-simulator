package pt.ulisboa.tecnico.socialsoftware.quizzes.commands.answer;

import pt.ulisboa.tecnico.socialsoftware.ms.messaging.Command;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.answer.aggregate.QuestionAnswerDto;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.question.aggregate.QuestionDto;

public class AnswerQuestionCommand extends Command {
    private Integer quizAggregateId;
    private Integer userAggregateId;
    private QuestionAnswerDto questionAnswerDto;
    private QuestionDto questionDto;

    public AnswerQuestionCommand(UnitOfWork unitOfWork, String serviceName, Integer quizAggregateId, Integer userAggregateId, QuestionAnswerDto questionAnswerDto, QuestionDto questionDto) {
        super(unitOfWork, serviceName, quizAggregateId);
        this.quizAggregateId = quizAggregateId;
        this.userAggregateId = userAggregateId;
        this.questionAnswerDto = questionAnswerDto;
        this.questionDto = questionDto;
    }

    public Integer getQuizAggregateId() { return quizAggregateId; }
    public Integer getUserAggregateId() { return userAggregateId; }
    public QuestionAnswerDto getQuestionAnswerDto() { return questionAnswerDto; }
    public QuestionDto getQuestionDto() { return questionDto; }
}
