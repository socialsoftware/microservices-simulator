package pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.quiz.service;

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
import pt.ulisboa.tecnico.socialsoftware.quizzes.commands.quiz.*;
import pt.ulisboa.tecnico.socialsoftware.quizzes.events.InvalidateQuizEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.exception.QuizzesErrorMessage;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.exception.QuizzesException;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.execution.aggregate.CourseExecutionDto;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.question.aggregate.QuestionDto;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.quiz.aggregate.*;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

import static pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.quiz.aggregate.QuizType.GENERATED;
import static pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.quiz.aggregate.QuizType.IN_CLASS;

@Service
public class QuizService {
    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;

    private final QuizRepository quizRepository;
    
    private final UnitOfWorkService<UnitOfWork> unitOfWorkService;

    @Autowired
    private QuizFactory quizFactory;
    
    public QuizService(UnitOfWorkService unitOfWorkService, QuizRepository quizRepository) {
        this.unitOfWorkService = unitOfWorkService;
        this.quizRepository = quizRepository;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizDto getQuizById(GetQuizByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return quizFactory.createQuizDto((Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(command.getAggregateId(), unitOfWork));
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizDto generateQuiz(GenerateQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizDto quizDto = command.getQuizDto();
        List<QuestionDto> questionDtos = command.getQuestionDtos();
        Integer numberOfQuestions = command.getNumberOfQuestions();
        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();
        QuizCourseExecution quizCourseExecution = new QuizCourseExecution(command.getCourseExecutionDto());

        if (questionDtos.size() < numberOfQuestions) {
            throw new QuizzesException(QuizzesErrorMessage.NOT_ENOUGH_QUESTIONS);
        }

        Set<Integer> questionPositions = new HashSet<>();
        while (questionPositions.size() < numberOfQuestions) {
            questionPositions.add(ThreadLocalRandom.current().nextInt(0, questionDtos.size()));
        }

        Set<QuizQuestion> quizQuestions = questionPositions.stream()
                .map(questionDtos::get)
                .map(QuizQuestion::new)
                .collect(Collectors.toSet());


        Quiz quiz = quizFactory.createQuiz(aggregateId, quizCourseExecution, quizQuestions, quizDto, GENERATED);
        quiz.setTitle("Generated Quiz Title");
        unitOfWorkService.registerChanged(quiz, unitOfWork);
        return quizFactory.createQuizDto(quiz);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizDto startTournamentQuiz(StartTournamentQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        /* must add more verifications */
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuizAggregateId(), unitOfWork);
        return quizFactory.createQuizDto(oldQuiz);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizDto createQuiz(CreateQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizDto quizDto = command.getQuizDto();
        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();

        Set<QuizQuestion> quizQuestions = command.getQuestions().stream()
                .map(QuizQuestion::new)
                .collect(Collectors.toSet());

        Quiz quiz = quizFactory.createQuiz(aggregateId, command.getQuizCourseExecution(), quizQuestions, quizDto, IN_CLASS);
        unitOfWorkService.registerChanged(quiz, unitOfWork);
        return quizFactory.createQuizDto(quiz);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizDto updateGeneratedQuiz(UpdateGeneratedQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizDto quizDto = command.getQuizDto();
        Set<Integer> topicsAggregateIds = command.getTopicsAggregateIds();
        Integer numberOfQuestions = command.getNumberOfQuestions();
        List<QuestionDto> questionDtos = command.getQuestionDtos();
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(quizDto.getAggregateId(), unitOfWork);
        Quiz newQuiz = quizFactory.createQuizFromExisting(oldQuiz);
        newQuiz.update(quizDto);

        if (topicsAggregateIds != null && numberOfQuestions != null) {
            if (questionDtos.size() < numberOfQuestions) {
                throw new QuizzesException(QuizzesErrorMessage.NOT_ENOUGH_QUESTIONS);
            }

            Set<QuizQuestion> quizQuestions = questionDtos.stream()
                    .map(QuizQuestion::new)
                    .collect(Collectors.toSet());

            newQuiz.setQuizQuestions(quizQuestions);
        }

        newQuiz.setTitle("Generated Quiz Title");
        unitOfWorkService.registerChanged(newQuiz, unitOfWork);
        return quizFactory.createQuizDto(newQuiz);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizDto updateQuiz(UpdateQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuizDto quizDto = command.getQuizDto();
        Set<QuizQuestion> quizQuestions = command.getQuizQuestions();
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(quizDto.getAggregateId(), unitOfWork);
        Quiz newQuiz = quizFactory.createQuizFromExisting(oldQuiz);


        if (quizDto.getTitle() != null) {
            newQuiz.setTitle(quizDto.getTitle());
            unitOfWorkService.registerChanged(newQuiz, unitOfWork);
        }

        if (quizDto.getAvailableDate() != null) {
            newQuiz.setAvailableDate(LocalDateTime.parse(quizDto.getAvailableDate()));
        }

        if (quizDto.getConclusionDate() != null) {
            newQuiz.setConclusionDate(LocalDateTime.parse(quizDto.getConclusionDate()));
        }

        if (quizDto.getResultsDate() != null) {
            newQuiz.setResultsDate(LocalDateTime.parse(quizDto.getResultsDate()));
        }

        if (quizQuestions != null && quizQuestions.size() > 0) {
            newQuiz.setQuizQuestions(quizQuestions);
        }

        return quizFactory.createQuizDto(newQuiz);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<QuizDto> getAvailableQuizzes(GetAvailableQuizzesCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        LocalDateTime now = DateHandler.now();
       return quizRepository.findAllQuizIdsByCourseExecution(command.getCourseExecutionAggregateId()).stream()
               .map(id -> (Quiz) unitOfWorkService.aggregateLoad(id, unitOfWork))
               .filter(quiz -> quiz.getAvailableDate().isAfter(now) && quiz.getConclusionDate().isBefore(now) && quiz.getQuizType() != GENERATED)
               .map(quiz -> (Quiz) unitOfWorkService.registerRead(quiz, unitOfWork))
               .map(QuizDto::new)
               .collect(Collectors.toList());
    }

    /************************************************ EVENT PROCESSING ************************************************/

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuizDto removeCourseExecution(RemoveCourseExecutionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuizAggregateId(), unitOfWork);
        Quiz newQuiz = quizFactory.createQuizFromExisting(oldQuiz);

        if (newQuiz.getQuizCourseExecution().getCourseExecutionAggregateId().equals(command.getCourseExecutionId())) {
            newQuiz.setState(Aggregate.AggregateState.INACTIVE);
            unitOfWorkService.registerChanged(newQuiz, unitOfWork);
            return new QuizDto(newQuiz);
        }
        
        return null;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateQuestion(UpdateQuestionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuizAggregateId(), unitOfWork);
        Quiz newQuiz = quizFactory.createQuizFromExisting(oldQuiz);

        QuizQuestion quizQuestion = newQuiz.findQuestion(command.getQuestionAggregateId());

        if (quizQuestion != null) {
            quizQuestion.setTitle(command.getTitle());
            quizQuestion.setContent(command.getContent());
            quizQuestion.setQuestionVersion(command.getAggregateVersion());
        }
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeQuizQuestion(RemoveQuizQuestionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuizAggregateId(), unitOfWork);
        Quiz newQuiz = quizFactory.createQuizFromExisting(oldQuiz);

        QuizQuestion quizQuestion = newQuiz.findQuestion(command.getQuestionAggregateId());

        if (quizQuestion != null) {
            newQuiz.setState(Aggregate.AggregateState.INACTIVE);
            quizQuestion.setState(Aggregate.AggregateState.DELETED);
            unitOfWorkService.registerEvent(new InvalidateQuizEvent(newQuiz.getAggregateId()), unitOfWork);
        }
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeQuiz(RemoveQuizCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Quiz oldQuiz = (Quiz) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuizAggregateId(), unitOfWork);
        Quiz newQuiz = quizFactory.createQuizFromExisting(oldQuiz);
        newQuiz.remove();
        unitOfWorkService.registerChanged(newQuiz, unitOfWork);
    }

}
