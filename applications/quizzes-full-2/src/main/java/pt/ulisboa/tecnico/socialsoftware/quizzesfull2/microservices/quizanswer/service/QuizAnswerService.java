package pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.ms.utils.DateHandler;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.quizanswer.AnswerQuestionCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.quizanswer.ConcludeQuizCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.quizanswer.CreateQuizAnswerCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.quizanswer.GetQuizAnswerByIdCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.quizanswer.GetQuizAnswerForStudentAndQuizCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.QuizAnswerQuestionAnswerEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.exception.QuizzesFull2ErrorMessage;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.exception.QuizzesFull2Exception;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.execution.aggregate.ExecutionDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quiz.aggregate.QuizDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.aggregate.QuestionAnswer;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.aggregate.QuestionAnswerDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.aggregate.QuizAnswer;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.aggregate.QuizAnswerCustomRepository;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.aggregate.QuizAnswerDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.aggregate.QuizAnswerFactory;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quizanswer.aggregate.QuizAnswerStudent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.user.aggregate.UserDto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
public class QuizAnswerService {
    private final QuizAnswerCustomRepository quizAnswerCustomRepository;
    private final QuizAnswerFactory quizAnswerFactory;
    private final UnitOfWorkService unitOfWorkService;
    private final AggregateIdGeneratorService aggregateIdGeneratorService;

    public QuizAnswerService(QuizAnswerCustomRepository quizAnswerCustomRepository,
                             QuizAnswerFactory quizAnswerFactory,
                             UnitOfWorkService unitOfWorkService,
                             AggregateIdGeneratorService aggregateIdGeneratorService) {
        this.quizAnswerCustomRepository = quizAnswerCustomRepository;
        this.quizAnswerFactory = quizAnswerFactory;
        this.unitOfWorkService = unitOfWorkService;
        this.aggregateIdGeneratorService = aggregateIdGeneratorService;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizAnswerDto getQuizAnswerById(GetQuizAnswerByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return loadQuizAnswerDto(command.getQuizAnswerAggregateId(), unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizAnswerDto getQuizAnswerForStudentAndQuiz(GetQuizAnswerForStudentAndQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer quizAnswerAggregateId = quizAnswerCustomRepository
                .findQuizAnswerIdByStudentAndQuiz(command.getUserAggregateId(), command.getQuizAggregateId())
                .orElseThrow(() -> new QuizzesFull2Exception(QuizzesFull2ErrorMessage.QUIZ_ANSWER_NOT_FOUND));

        return loadQuizAnswerDto(quizAnswerAggregateId, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizAnswerDto createQuizAnswer(CreateQuizAnswerCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizDto quizDto = command.getQuizDto();
        UserDto userDto = command.getUserDto();
        ExecutionDto executionDto = command.getExecutionDto();
        List<QuestionAnswerDto> questionAnswers = command.getQuestionAnswers();
        if (!Objects.equals(quizDto.getExecutionAggregateId(), executionDto.getAggregateId())) {
            throw new QuizzesFull2Exception(
                    QuizzesFull2ErrorMessage.COURSE_EXECUTION_SAME_QUIZ_COURSE_EXECUTION);
        }
        if (quizAnswerCustomRepository
                .findQuizAnswerIdByStudentAndQuiz(userDto.getAggregateId(), quizDto.getAggregateId())
                .isPresent()) {
            throw new QuizzesFull2Exception(QuizzesFull2ErrorMessage.UNIQUE_QUIZ_ANSWER_PER_STUDENT);
        }

        LocalDateTime now = DateHandler.now();
        QuizAnswer quizAnswer = quizAnswerFactory.createQuizAnswer(
                aggregateIdGeneratorService.getNewAggregateId(),
                quizDto.getAggregateId(), quizDto.getVersion(),
                userDto.getAggregateId(), userDto.getName(), userDto.getVersion(),
                executionDto.getAggregateId(), executionDto.getVersion(), now, now);

        questionAnswers.forEach(questionAnswerDto -> quizAnswer.addQuestionAnswer(
                new QuestionAnswer(questionAnswerDto.getQuestionAggregateId(),
                        questionAnswerDto.getQuestionVersion(), questionAnswerDto.getCorrectOptionKey())));

        unitOfWorkService.registerChanged(quizAnswer, unitOfWork);
        return quizAnswerFactory.createQuizAnswerDto(quizAnswer);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void answerQuestion(AnswerQuestionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer quizAnswerAggregateId = command.getQuizAnswerAggregateId();
        Integer questionAggregateId = command.getQuestionAggregateId();
        Integer optionSequenceChoice = command.getOptionSequenceChoice();
        Integer optionKey = command.getOptionKey();
        Integer timeTaken = command.getTimeTaken();
        QuizAnswer oldQuizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(
                quizAnswerAggregateId, unitOfWork);
        QuizAnswer newQuizAnswer = quizAnswerFactory.createQuizAnswerCopy(oldQuizAnswer);

        QuestionAnswer questionAnswer = findQuestionAnswer(newQuizAnswer, questionAggregateId);
        if (questionAnswer == null) {
            throw new QuizzesFull2Exception(QuizzesFull2ErrorMessage.QUESTION_NOT_IN_QUIZ_ANSWER);
        }

        questionAnswer.setOptionSequenceChoice(optionSequenceChoice);
        questionAnswer.setOptionKey(optionKey);
        questionAnswer.setCorrect(Objects.equals(optionKey, questionAnswer.getCorrectOptionKey()));
        questionAnswer.setTimeTaken(timeTaken);

        LocalDateTime answerTime = DateHandler.now();
        unitOfWorkService.registerChanged(newQuizAnswer, unitOfWork);
        unitOfWorkService.registerEvent(new QuizAnswerQuestionAnswerEvent(
                newQuizAnswer.getAggregateId(), questionAggregateId,
                newQuizAnswer.getQuiz().getQuizAggregateId(),
                newQuizAnswer.getStudent().getUserAggregateId(),
                questionAnswer.getCorrect(), answerTime), unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void concludeQuiz(ConcludeQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizAnswer oldQuizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(
                command.getQuizAnswerAggregateId(), unitOfWork);
        QuizAnswer newQuizAnswer = quizAnswerFactory.createQuizAnswerCopy(oldQuizAnswer);

        newQuizAnswer.setCompleted(true);

        unitOfWorkService.registerChanged(newQuizAnswer, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void setStudentName(Integer quizAnswerAggregateId, Integer userAggregateId, String userName,
                               Long userVersion, UnitOfWork unitOfWork) {
        QuizAnswer oldQuizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(
                quizAnswerAggregateId, unitOfWork);
        QuizAnswer newQuizAnswer = quizAnswerFactory.createQuizAnswerCopy(oldQuizAnswer);

        QuizAnswerStudent student = newQuizAnswer.getStudent();
        if (!userAggregateId.equals(student.getUserAggregateId())) {
            return;
        }
        if (student.getUserVersion() != null && student.getUserVersion() >= userVersion) {
            return;   // stale or replayed event
        }
        student.setUserName(userName);
        student.setUserVersion(userVersion);

        unitOfWorkService.registerChanged(newQuizAnswer, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void setQuestionVersion(Integer quizAnswerAggregateId, Integer questionAggregateId,
                                   Long questionVersion, UnitOfWork unitOfWork) {
        QuizAnswer oldQuizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(
                quizAnswerAggregateId, unitOfWork);
        QuizAnswer newQuizAnswer = quizAnswerFactory.createQuizAnswerCopy(oldQuizAnswer);

        QuestionAnswer questionAnswer = findQuestionAnswer(newQuizAnswer, questionAggregateId);
        if (questionAnswer == null) {
            return;
        }
        if (questionAnswer.getQuestionVersion() != null
                && questionAnswer.getQuestionVersion() >= questionVersion) {
            return;   // stale or replayed event
        }
        questionAnswer.setQuestionVersion(questionVersion);

        unitOfWorkService.registerChanged(newQuizAnswer, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeForDeletedStudent(Integer quizAnswerAggregateId, Integer userAggregateId,
                                        UnitOfWork unitOfWork) {
        QuizAnswer oldQuizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(
                quizAnswerAggregateId, unitOfWork);
        QuizAnswer newQuizAnswer = quizAnswerFactory.createQuizAnswerCopy(oldQuizAnswer);

        if (!userAggregateId.equals(newQuizAnswer.getStudent().getUserAggregateId())) {
            return;
        }
        newQuizAnswer.remove();

        unitOfWorkService.registerChanged(newQuizAnswer, unitOfWork);
    }

    // Anchored on the execution, so every quiz answer of that execution is delivered the disenroll
    // event; only the disenrolled student's own session may be removed.
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeForDisenrolledStudent(Integer quizAnswerAggregateId, Integer executionAggregateId,
                                            Integer userAggregateId, UnitOfWork unitOfWork) {
        QuizAnswer oldQuizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(
                quizAnswerAggregateId, unitOfWork);
        QuizAnswer newQuizAnswer = quizAnswerFactory.createQuizAnswerCopy(oldQuizAnswer);

        if (!executionAggregateId.equals(newQuizAnswer.getExecution().getExecutionAggregateId())
                || !userAggregateId.equals(newQuizAnswer.getStudent().getUserAggregateId())) {
            return;
        }
        newQuizAnswer.remove();

        unitOfWorkService.registerChanged(newQuizAnswer, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeForDeletedExecution(Integer quizAnswerAggregateId, Integer executionAggregateId,
                                          UnitOfWork unitOfWork) {
        QuizAnswer oldQuizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(
                quizAnswerAggregateId, unitOfWork);
        QuizAnswer newQuizAnswer = quizAnswerFactory.createQuizAnswerCopy(oldQuizAnswer);

        if (!executionAggregateId.equals(newQuizAnswer.getExecution().getExecutionAggregateId())) {
            return;
        }
        newQuizAnswer.remove();

        unitOfWorkService.registerChanged(newQuizAnswer, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeForInvalidatedQuiz(Integer quizAnswerAggregateId, Integer quizAggregateId,
                                         UnitOfWork unitOfWork) {
        QuizAnswer oldQuizAnswer = (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(
                quizAnswerAggregateId, unitOfWork);
        QuizAnswer newQuizAnswer = quizAnswerFactory.createQuizAnswerCopy(oldQuizAnswer);

        if (!quizAggregateId.equals(newQuizAnswer.getQuiz().getQuizAggregateId())) {
            return;
        }
        newQuizAnswer.remove();

        unitOfWorkService.registerChanged(newQuizAnswer, unitOfWork);
    }

    private QuizAnswerDto loadQuizAnswerDto(Integer quizAnswerAggregateId, UnitOfWork unitOfWork) {
        return quizAnswerFactory.createQuizAnswerDto(
                (QuizAnswer) unitOfWorkService.aggregateLoadAndRegisterRead(quizAnswerAggregateId, unitOfWork));
    }

    private static QuestionAnswer findQuestionAnswer(QuizAnswer quizAnswer, Integer questionAggregateId) {
        return quizAnswer.getQuestionAnswers().stream()
                .filter(questionAnswer -> questionAggregateId.equals(questionAnswer.getQuestionAggregateId()))
                .findFirst()
                .orElse(null);
    }
}
