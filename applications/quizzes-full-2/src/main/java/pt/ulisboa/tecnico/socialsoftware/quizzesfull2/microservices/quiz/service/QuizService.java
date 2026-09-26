package pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quiz.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.ms.utils.DateHandler;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.quiz.CreateQuizCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.quiz.DeleteQuizCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.quiz.GetQuizByIdCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.quiz.GetQuizzesForExecutionCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.quiz.UpdateQuizCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.InvalidateQuizEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.execution.aggregate.ExecutionDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quiz.aggregate.Quiz;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quiz.aggregate.QuizCustomRepository;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quiz.aggregate.QuizDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quiz.aggregate.QuizFactory;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quiz.aggregate.QuizQuestion;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.quiz.aggregate.QuizQuestionDto;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class QuizService {
    private final QuizCustomRepository quizCustomRepository;
    private final QuizFactory quizFactory;
    private final UnitOfWorkService unitOfWorkService;
    private final AggregateIdGeneratorService aggregateIdGeneratorService;

    public QuizService(QuizCustomRepository quizCustomRepository,
                       QuizFactory quizFactory,
                       UnitOfWorkService unitOfWorkService,
                       AggregateIdGeneratorService aggregateIdGeneratorService) {
        this.quizCustomRepository = quizCustomRepository;
        this.quizFactory = quizFactory;
        this.unitOfWorkService = unitOfWorkService;
        this.aggregateIdGeneratorService = aggregateIdGeneratorService;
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
    public List<QuizDto> getQuizzesForExecution(GetQuizzesForExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return quizCustomRepository.findQuizIdsByExecution(command.getExecutionAggregateId()).stream()
                .map(quizAggregateId -> quizFactory.createQuizDto(
                        (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(quizAggregateId, unitOfWork)))
                .collect(Collectors.toList());
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizDto createQuiz(CreateQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizDto quizDto = command.getQuizDto();
        ExecutionDto executionDto = command.getExecutionDto();
        List<QuizQuestionDto> questions = command.getQuestions();
        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();
        Quiz quiz = quizFactory.createQuiz(aggregateId, executionDto.getAggregateId(), executionDto.getVersion(),
                quizDto.getTitle(), DateHandler.now(), quizDto.getAvailableDate(), quizDto.getConclusionDate(),
                quizDto.getResultsDate(), quizDto.getQuizType());

        questions.forEach(questionDto -> quiz.addQuestion(toQuizQuestion(questionDto)));

        unitOfWorkService.registerChanged(quiz, unitOfWork);
        return quizFactory.createQuizDto(quiz);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateQuiz(UpdateQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuizAggregateId(), unitOfWork);
        Quiz newQuiz = quizFactory.createQuizCopy(oldQuiz);

        newQuiz.setTitle(command.getTitle());
        newQuiz.setAvailableDate(command.getAvailableDate());
        newQuiz.setConclusionDate(command.getConclusionDate());
        newQuiz.setResultsDate(command.getResultsDate());
        newQuiz.setQuestions(command.getQuestions().stream().map(QuizService::toQuizQuestion).collect(Collectors.toList()));

        unitOfWorkService.registerChanged(newQuiz, unitOfWork);
    }

    // The compensating undo for a saga step that created this quiz. It publishes nothing: an
    // InvalidateQuizEvent would tell subscribers a quiz they were told about has become invalid,
    // and a compensated quiz is one they were never told about.
    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void deleteQuiz(DeleteQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuizAggregateId(), unitOfWork);
        Quiz newQuiz = quizFactory.createQuizCopy(oldQuiz);

        newQuiz.remove();

        unitOfWorkService.registerChanged(newQuiz, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void setQuestionDetails(Integer quizAggregateId, Integer questionAggregateId, String title,
                                   String content, Long questionVersion, UnitOfWork unitOfWork) {
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(quizAggregateId, unitOfWork);
        Quiz newQuiz = quizFactory.createQuizCopy(oldQuiz);

        QuizQuestion question = findQuestion(newQuiz, questionAggregateId);
        if (question == null) {
            return;
        }
        if (question.getQuestionVersion() != null && question.getQuestionVersion() >= questionVersion) {
            return;   // stale or replayed event
        }
        question.setTitle(title);
        question.setContent(content);
        question.setQuestionVersion(questionVersion);

        unitOfWorkService.registerChanged(newQuiz, unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void invalidateForDeletedQuestion(Integer quizAggregateId, Integer questionAggregateId,
                                             UnitOfWork unitOfWork) {
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(quizAggregateId, unitOfWork);
        Quiz newQuiz = quizFactory.createQuizCopy(oldQuiz);

        if (findQuestion(newQuiz, questionAggregateId) == null) {
            return;
        }
        newQuiz.remove();

        unitOfWorkService.registerChanged(newQuiz, unitOfWork);
        unitOfWorkService.registerEvent(new InvalidateQuizEvent(newQuiz.getAggregateId()), unitOfWork);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeForDeletedExecution(Integer quizAggregateId, Integer executionAggregateId,
                                          UnitOfWork unitOfWork) {
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(quizAggregateId, unitOfWork);
        Quiz newQuiz = quizFactory.createQuizCopy(oldQuiz);

        if (!executionAggregateId.equals(newQuiz.getExecution().getExecutionAggregateId())) {
            return;
        }
        newQuiz.remove();

        unitOfWorkService.registerChanged(newQuiz, unitOfWork);
    }

    private static QuizQuestion findQuestion(Quiz quiz, Integer questionAggregateId) {
        return quiz.getQuestions().stream()
                .filter(question -> questionAggregateId.equals(question.getQuestionAggregateId()))
                .findFirst()
                .orElse(null);
    }

    private static QuizQuestion toQuizQuestion(QuizQuestionDto questionDto) {
        return new QuizQuestion(questionDto.getQuestionAggregateId(), questionDto.getQuestionVersion(),
                questionDto.getTitle(), questionDto.getContent());
    }
}
