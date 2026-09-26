package pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quiz.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.aggregate.GenericSagaState;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.sagas.aggregate.SagaAggregate;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.quiz.CreateQuizCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.quiz.GetQuizByIdCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.quiz.UpdateQuizCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.InvalidateQuizEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quiz.aggregate.Quiz;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quiz.aggregate.QuizCustomRepository;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quiz.aggregate.QuizDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quiz.aggregate.QuizFactory;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quiz.aggregate.QuizQuestion;

import java.util.Set;
import java.util.stream.Collectors;

@Service
public class QuizService {

    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;

    @Autowired
    private QuizFactory quizFactory;

    private final UnitOfWorkService<UnitOfWork> unitOfWorkService;
    private final QuizCustomRepository quizRepository;

    public QuizService(UnitOfWorkService unitOfWorkService, QuizCustomRepository quizRepository) {
        this.unitOfWorkService = unitOfWorkService;
        this.quizRepository = quizRepository;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizDto getQuizById(GetQuizByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return quizFactory.createQuizDto(
                (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuizAggregateId(), unitOfWork));
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizDto createQuiz(CreateQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();
        Quiz quiz = quizFactory.createQuiz(aggregateId, command.getTitle(), command.getAvailableDate(),
                command.getConclusionDate(), command.getResultsDate(), command.getQuizType(),
                command.getQuizExecution(), command.getQuestions());
        unitOfWorkService.registerChanged(quiz, unitOfWork);
        return quizFactory.createQuizDto(quiz);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateQuiz(UpdateQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuizAggregateId(), unitOfWork);
        Quiz newQuiz = quizFactory.createQuizCopy(oldQuiz);
        newQuiz.setAvailableDate(command.getAvailableDate());
        newQuiz.setConclusionDate(command.getConclusionDate());
        newQuiz.setResultsDate(command.getResultsDate());
        Set<QuizQuestion> questions = command.getQuestions();
        if (questions != null) {
            newQuiz.setQuestions(questions);
        }
        unitOfWorkService.registerChanged(newQuiz, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateQuestionInQuiz(Integer quizAggregateId, Integer questionAggregateId,
                                     String title, String content, UnitOfWork unitOfWork) {
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(quizAggregateId, unitOfWork);
        if (!GenericSagaState.NOT_IN_SAGA.equals(((SagaAggregate) oldQuiz).getSagaState())) {
            return;
        }
        Quiz newQuiz = quizFactory.createQuizCopy(oldQuiz);
        for (QuizQuestion q : newQuiz.getQuestions()) {
            if (q.getQuestionAggregateId().equals(questionAggregateId)) {
                q.setTitle(title);
                q.setContent(content);
                break;
            }
        }
        unitOfWorkService.registerChanged(newQuiz, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeQuestionFromQuiz(Integer quizAggregateId, Integer questionAggregateId,
                                       UnitOfWork unitOfWork) {
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(quizAggregateId, unitOfWork);
        if (!GenericSagaState.NOT_IN_SAGA.equals(((SagaAggregate) oldQuiz).getSagaState())) {
            return;
        }
        Quiz newQuiz = quizFactory.createQuizCopy(oldQuiz);
        newQuiz.getQuestions().removeIf(q -> q.getQuestionAggregateId().equals(questionAggregateId));
        newQuiz.remove();
        unitOfWorkService.registerChanged(newQuiz, unitOfWork);
        unitOfWorkService.registerEvent(new InvalidateQuizEvent(quizAggregateId), unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void invalidateQuiz(Integer quizAggregateId, UnitOfWork unitOfWork) {
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(quizAggregateId, unitOfWork);
        if (!GenericSagaState.NOT_IN_SAGA.equals(((SagaAggregate) oldQuiz).getSagaState())) {
            return;
        }
        Quiz newQuiz = quizFactory.createQuizCopy(oldQuiz);
        newQuiz.remove();
        unitOfWorkService.registerChanged(newQuiz, unitOfWork);
        unitOfWorkService.registerEvent(new InvalidateQuizEvent(quizAggregateId), unitOfWork);
    }
}
