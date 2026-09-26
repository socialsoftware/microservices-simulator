package pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.service;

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
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.quizanswer.AnswerQuestionCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.quizanswer.ConcludeQuizCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.quizanswer.CreateQuizAnswerCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.quizanswer.GetQuizAnswerByIdCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.quizanswer.GetQuizAnswerByQuizIdAndStudentIdCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.QuizAnswerQuestionAnswerEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.exception.QuizzesFullException;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.aggregate.QuestionAnswer;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.aggregate.QuizAnswer;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.aggregate.QuizAnswerCustomRepository;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.aggregate.QuizAnswerDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.quizanswer.aggregate.QuizAnswerFactory;

import static pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.exception.QuizzesFullErrorMessage.QUIZ_ANSWER_NOT_FOUND;
import static pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.exception.QuizzesFullErrorMessage.UNIQUE_QUIZ_ANSWER_PER_STUDENT;

@Service
public class QuizAnswerService {

    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;

    @Autowired
    private QuizAnswerFactory quizAnswerFactory;

    private final UnitOfWorkService<UnitOfWork> unitOfWorkService;
    private final QuizAnswerCustomRepository quizAnswerRepository;

    public QuizAnswerService(UnitOfWorkService unitOfWorkService, QuizAnswerCustomRepository quizAnswerRepository) {
        this.unitOfWorkService = unitOfWorkService;
        this.quizAnswerRepository = quizAnswerRepository;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizAnswerDto getQuizAnswerById(GetQuizAnswerByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return quizAnswerFactory.createQuizAnswerDto(
                (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuizAnswerAggregateId(), unitOfWork));
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizAnswerDto createQuizAnswer(CreateQuizAnswerCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer quizAggregateId = command.getQuizAggregateId();
        Integer userAggregateId = command.getUserAggregateId();
        // [P3] UNIQUE_QUIZ_ANSWER_PER_STUDENT
        if (quizAnswerRepository.findByQuizAggregateIdAndUserAggregateId(quizAggregateId, userAggregateId).isPresent()) {
            throw new QuizzesFullException(UNIQUE_QUIZ_ANSWER_PER_STUDENT);
        }

        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();
        QuizAnswer quizAnswer = quizAnswerFactory.createQuizAnswer(aggregateId,
                quizAggregateId, command.getQuizVersion(), userAggregateId, command.getUserVersion(),
                command.getUserName(), command.getUserUsername(),
                command.getExecutionAggregateId(), command.getExecutionVersion());
        unitOfWorkService.registerChanged(quizAnswer, unitOfWork);
        return quizAnswerFactory.createQuizAnswerDto(quizAnswer);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void answerQuestion(AnswerQuestionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer quizAnswerAggregateId = command.getQuizAnswerAggregateId();
        Integer optionKey = command.getOptionKey();
        QuizAnswer old = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(quizAnswerAggregateId, unitOfWork);
        QuizAnswer newQA = quizAnswerFactory.createQuizAnswerCopy(old);
        newQA.addQuestionAnswer(new QuestionAnswer(command.getQuestionAggregateId(), command.getQuestionVersion(),
                optionKey, optionKey, null, command.getTimeTaken()));
        unitOfWorkService.registerChanged(newQA, unitOfWork);
        unitOfWorkService.registerEvent(
                new QuizAnswerQuestionAnswerEvent(quizAnswerAggregateId, newQA.getQuizAggregateId(), newQA.getUserAggregateId()),
                unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void concludeQuiz(ConcludeQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizAnswer old = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuizAnswerAggregateId(), unitOfWork);
        QuizAnswer newQA = quizAnswerFactory.createQuizAnswerCopy(old);
        newQA.setCompleted(true);
        unitOfWorkService.registerChanged(newQA, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeQuizAnswer(Integer quizAnswerAggregateId, UnitOfWork unitOfWork) {
        QuizAnswer old = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(quizAnswerAggregateId, unitOfWork);
        if (!GenericSagaState.NOT_IN_SAGA.equals(((SagaAggregate) old).getSagaState())) {
            return;
        }
        QuizAnswer copy = quizAnswerFactory.createQuizAnswerCopy(old);
        copy.remove();
        unitOfWorkService.registerChanged(copy, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeQuizAnswerIfUserMatches(Integer quizAnswerAggregateId, Integer userId, UnitOfWork unitOfWork) {
        QuizAnswer old = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(quizAnswerAggregateId, unitOfWork);
        if (!GenericSagaState.NOT_IN_SAGA.equals(((SagaAggregate) old).getSagaState())) {
            return;
        }
        if (!old.getUserAggregateId().equals(userId)) {
            return;
        }
        QuizAnswer copy = quizAnswerFactory.createQuizAnswerCopy(old);
        copy.remove();
        unitOfWorkService.registerChanged(copy, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateStudentName(Integer quizAnswerAggregateId, String name, UnitOfWork unitOfWork) {
        QuizAnswer old = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(quizAnswerAggregateId, unitOfWork);
        if (!GenericSagaState.NOT_IN_SAGA.equals(((SagaAggregate) old).getSagaState())) {
            return;
        }
        QuizAnswer copy = quizAnswerFactory.createQuizAnswerCopy(old);
        copy.setUserName(name);
        unitOfWorkService.registerChanged(copy, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void anonymizeStudent(Integer quizAnswerAggregateId, String name, String username, UnitOfWork unitOfWork) {
        QuizAnswer old = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(quizAnswerAggregateId, unitOfWork);
        if (!GenericSagaState.NOT_IN_SAGA.equals(((SagaAggregate) old).getSagaState())) {
            return;
        }
        QuizAnswer copy = quizAnswerFactory.createQuizAnswerCopy(old);
        copy.setUserName(name);
        copy.setUserUsername(username);
        unitOfWorkService.registerChanged(copy, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateQuestionVersionInQuizAnswer(Integer quizAnswerAggregateId, Integer questionAggregateId, Long newVersion, UnitOfWork unitOfWork) {
        QuizAnswer old = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(quizAnswerAggregateId, unitOfWork);
        if (!GenericSagaState.NOT_IN_SAGA.equals(((SagaAggregate) old).getSagaState())) {
            return;
        }
        QuizAnswer copy = quizAnswerFactory.createQuizAnswerCopy(old);
        for (QuestionAnswer qa : copy.getQuestionAnswers()) {
            if (qa.getQuestionAggregateId().equals(questionAggregateId)) {
                qa.setQuestionVersion(newVersion);
                break;
            }
        }
        unitOfWorkService.registerChanged(copy, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizAnswerDto getQuizAnswerByQuizIdAndStudentId(GetQuizAnswerByQuizIdAndStudentIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizAnswer found = quizAnswerRepository.findByQuizAggregateIdAndUserAggregateId(command.getQuizAggregateId(), command.getUserAggregateId())
                .orElseThrow(() -> new QuizzesFullException(QUIZ_ANSWER_NOT_FOUND));
        return quizAnswerFactory.createQuizAnswerDto(
                (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(found.getAggregateId(), unitOfWork));
    }
}
