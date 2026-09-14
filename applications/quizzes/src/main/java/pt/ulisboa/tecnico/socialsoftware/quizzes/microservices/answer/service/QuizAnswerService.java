package pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.answer.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.utils.DateHandler;
import pt.ulisboa.tecnico.socialsoftware.quizzes.commands.answer.*;
import pt.ulisboa.tecnico.socialsoftware.quizzes.events.QuizAnswerQuestionAnswerEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.answer.aggregate.*;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.exception.QuizzesErrorMessage;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.exception.QuizzesException;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.question.aggregate.QuestionDto;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.quiz.aggregate.QuizDto;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.user.aggregate.UserDto;

@Service
public class QuizAnswerService {
    private final UnitOfWorkService<UnitOfWork> unitOfWorkService;
    private final QuizAnswerCustomRepository quizAnswerRepository;
    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;
    @Autowired
    private QuizAnswerFactory quizAnswerFactory;

    public QuizAnswerService(UnitOfWorkService unitOfWorkService, QuizAnswerCustomRepository quizAnswerRepository) {
        this.unitOfWorkService = unitOfWorkService;
        this.quizAnswerRepository = quizAnswerRepository;
    }

    private QuizAnswer getQuizAnswerByQuizIdAndUserId(Integer quizAggregateId, Integer userAggregateId,
            UnitOfWork unitOfWork) {
        Integer quizAnswerId = quizAnswerRepository.findQuizAnswerIdByQuizIdAndUserId(quizAggregateId, userAggregateId)
                .orElseThrow(() -> new QuizzesException(QuizzesErrorMessage.NO_USER_ANSWER_FOR_QUIZ, quizAggregateId,
                        userAggregateId));

        QuizAnswer quizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(quizAnswerId, unitOfWork);

        if (quizAnswer.getState() == Aggregate.AggregateState.DELETED) {
            throw new QuizzesException(QuizzesErrorMessage.QUIZ_ANSWER_DELETED, quizAnswer.getAggregateId());
        }

        return quizAnswer;
    }

    @CommandHandler
    public QuizAnswerDto getQuizAnswerDtoByQuizIdAndUserId(GetQuizAnswerDtoByQuizIdAndUserIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer quizAggregateId = command.getQuizAggregateId();
        Integer userAggregateId = command.getUserAggregateId();
        Integer quizAnswerId = quizAnswerRepository.findQuizAnswerIdByQuizIdAndUserId(quizAggregateId, userAggregateId)
                .orElseThrow(() -> new QuizzesException(QuizzesErrorMessage.NO_USER_ANSWER_FOR_QUIZ, quizAggregateId,
                        userAggregateId));

        QuizAnswer quizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(quizAnswerId, unitOfWork);

        if (quizAnswer.getState() == Aggregate.AggregateState.DELETED) {
            throw new QuizzesException(QuizzesErrorMessage.QUIZ_ANSWER_DELETED, quizAnswer.getAggregateId());
        }

        return quizAnswerFactory.createQuizAnswerDto(quizAnswer);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizAnswerDto startQuiz(StartQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer quizAggregateId = command.getQuizAggregateId();
        Integer courseExecutionAggregateId = command.getCourseExecutionAggregateId();
        QuizDto quizDto = command.getQuizDto();
        UserDto userDto = command.getUserDto();
        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();

        // COURSE_EXECUTION_SAME_QUIZ_COURSE_EXECUTION
        if (!courseExecutionAggregateId.equals(quizDto.getCourseExecutionAggregateId())) {
            throw new QuizzesException(QuizzesErrorMessage.QUIZ_DOES_NOT_BELONG_TO_COURSE_EXECUTION, quizAggregateId,
                    courseExecutionAggregateId);
        }

        // UNIQUE_QUIZ_ANSWER_PER_STUDENT (Layer 2 guard)
        if (quizAnswerRepository.existsByQuizIdAndStudentId(quizAggregateId, userDto.getAggregateId())) {
            throw new QuizzesException(QuizzesErrorMessage.QUIZ_ALREADY_STARTED_BY_STUDENT, userDto.getAggregateId(), quizAggregateId);
        }

        // QUESTIONS_ANSWER_QUESTIONS_BELONG_TO_QUIZ because questions come from the quiz
        QuizAnswer quizAnswer = quizAnswerFactory.createQuizAnswer(aggregateId,
                new AnswerCourseExecution(quizDto.getCourseExecutionAggregateId(), quizDto.getCourseExecutionVersion()),
                new AnswerStudent(userDto), new AnsweredQuiz(quizDto));

        quizAnswer.setAnswerDate(DateHandler.now());

        unitOfWorkService.registerChanged(quizAnswer, unitOfWork);
        return quizAnswerFactory.createQuizAnswerDto(quizAnswer);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void answerQuestion(AnswerQuestionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer quizAggregateId = command.getQuizAggregateId();
        Integer userAggregateId = command.getUserAggregateId();
        QuizAnswer oldQuizAnswer = getQuizAnswerByQuizIdAndUserId(quizAggregateId, userAggregateId, unitOfWork);
        QuizAnswer newQuizAnswer = quizAnswerFactory.createQuizAnswerFromExisting(oldQuizAnswer);

        QuestionAnswer questionAnswer = new QuestionAnswer(command.getQuestionAnswerDto(), command.getQuestionDto());
        newQuizAnswer.addQuestionAnswer(questionAnswer);
        unitOfWorkService.registerChanged(newQuizAnswer, unitOfWork);
        unitOfWorkService.registerEvent(new QuizAnswerQuestionAnswerEvent(newQuizAnswer.getAggregateId(),
                questionAnswer.getQuestionAggregateId(), quizAggregateId, userAggregateId, questionAnswer.isCorrect()),
                unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void concludeQuiz(ConcludeQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizAnswer oldQuizAnswer = getQuizAnswerByQuizIdAndUserId(command.getQuizAggregateId(), command.getUserAggregateId(), unitOfWork);
        QuizAnswer newQuizAnswer = quizAnswerFactory.createQuizAnswerFromExisting(oldQuizAnswer);

        newQuizAnswer.setCompleted(true);
        unitOfWorkService.registerChanged(newQuizAnswer, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeQuizAnswer(RemoveQuizAnswerCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizAnswer oldQuizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuizAnswerAggregateId(),
                unitOfWork);
        QuizAnswer newQuizAnsewer = quizAnswerFactory.createQuizAnswerFromExisting(oldQuizAnswer);
        newQuizAnsewer.remove();
        unitOfWorkService.registerChanged(newQuizAnsewer, unitOfWork);
    }

    /************************************************
     * EVENT PROCESSING
     ************************************************/

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateUserName(UpdateUserNameCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizAnswer oldQuizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(command.getAnswerAggregateId(),
                unitOfWork);
        QuizAnswer newQuizAnswer = quizAnswerFactory.createQuizAnswerFromExisting(oldQuizAnswer);

        if (!newQuizAnswer.getAnswerCourseExecution().getCourseExecutionAggregateId().equals(command.getExecutionAggregateId())) {
            return;
        }

        if (newQuizAnswer.getStudent().getStudentAggregateId().equals(command.getUserAggregateId())) {
            newQuizAnswer.getStudent().setName(command.getName());
            newQuizAnswer.getAnswerCourseExecution().setCourseExecutionVersion(command.getEventVersion());
            unitOfWorkService.registerChanged(newQuizAnswer, unitOfWork);
        }
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizAnswer removeUser(RemoveUserFromQuizAnswerCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizAnswer oldQuizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(command.getAnswerAggregateId(),
                unitOfWork);
        if (oldQuizAnswer != null && oldQuizAnswer.getStudent().getStudentAggregateId().equals(command.getUserAggregateId())
                && oldQuizAnswer.getVersion() >= command.getAggregateVersion()) {
            return null;
        }

        QuizAnswer newQuizAnswer = quizAnswerFactory.createQuizAnswerFromExisting(oldQuizAnswer);
        newQuizAnswer.getStudent().setStudentState(Aggregate.AggregateState.DELETED);
        newQuizAnswer.setState(Aggregate.AggregateState.INACTIVE);
        unitOfWorkService.registerChanged(newQuizAnswer, unitOfWork);
        return newQuizAnswer;
    }

    @CommandHandler
    public QuizAnswer removeQuestion(RemoveQuestionFromQuizAnswerCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizAnswer oldQuizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(command.getAnswerAggregateId(),
                unitOfWork);
        QuestionAnswer questionAnswer = oldQuizAnswer.findQuestionAnswer(command.getQuestionAggregateId());

        if (questionAnswer == null) {
            return null;
        }

        QuizAnswer newQuizAnswer = quizAnswerFactory.createQuizAnswerFromExisting(oldQuizAnswer);
        questionAnswer.setState(Aggregate.AggregateState.DELETED);
        newQuizAnswer.setState(Aggregate.AggregateState.INACTIVE);
        unitOfWorkService.registerChanged(newQuizAnswer, unitOfWork);
        return newQuizAnswer;
    }
}
