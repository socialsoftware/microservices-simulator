package pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.question.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.quizzes.commands.question.*;
import pt.ulisboa.tecnico.socialsoftware.quizzes.events.CreateQuestionEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzes.events.DeleteQuestionEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzes.events.UpdateQuestionEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.question.aggregate.*;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.topic.aggregate.TopicDto;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class QuestionService {
    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;

    private final QuestionRepository questionRepository;

    private final UnitOfWorkService<UnitOfWork> unitOfWorkService;

    @Autowired
    private QuestionFactory questionFactory;

    public QuestionService(UnitOfWorkService unitOfWorkService, QuestionRepository questionRepository) {
        this.unitOfWorkService = unitOfWorkService;
        this.questionRepository = questionRepository;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuestionDto getQuestionById(GetQuestionByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return questionFactory
                .createQuestionDto((Question) unitOfWorkService.aggregateLoadAndRegisterRead(command.getAggregateId(), unitOfWork));
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<QuestionDto> findQuestionsByCourseAggregateId(FindQuestionsByCourseAggregateIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer courseAggregateId = command.getCourseAggregateId();
        return questionRepository.findAll().stream()
                .filter(q -> q.getQuestionCourse().getCourseAggregateId() == courseAggregateId)
                .map(Question::getAggregateId)
                .distinct()
                .map(id -> (Question) unitOfWorkService.aggregateLoadAndRegisterRead(id, unitOfWork))
                .map(QuestionDto::new)
                .collect(Collectors.toList());
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuestionDto createQuestion(CreateQuestionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuestionCourse course = command.getCourse();
        QuestionDto questionDto = command.getQuestionDto();
        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();

        List<QuestionTopic> questionTopics = command.getTopics().stream()
                .map(QuestionTopic::new)
                .collect(Collectors.toList());

        Question question = questionFactory.createQuestion(aggregateId, course, questionDto, questionTopics);
        unitOfWorkService.registerChanged(question, unitOfWork);
        unitOfWorkService.registerEvent(
                new CreateQuestionEvent(course.getCourseAggregateId()), unitOfWork);
        return questionFactory.createQuestionDto(question);
    }

    private void checkInput(QuestionCourse course, QuestionDto questionDto) {
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateQuestion(UpdateQuestionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        QuestionDto questionDto = command.getQuestionDto();
        Question oldQuestion = (Question) unitOfWorkService.aggregateLoadAndRegisterRead(questionDto.getAggregateId(),
                unitOfWork);
        Question newQuestion = questionFactory.createQuestionFromExisting(oldQuestion);
        newQuestion.update(questionDto);
        unitOfWorkService.registerChanged(newQuestion, unitOfWork);
        unitOfWorkService.registerEvent(
                new UpdateQuestionEvent(newQuestion.getAggregateId(), newQuestion.getTitle(), newQuestion.getContent()),
                unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void removeQuestion(RemoveQuestionCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Question oldQuestion = (Question) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuestionAggregateId(), unitOfWork);
        Question newQuestion = questionFactory.createQuestionFromExisting(oldQuestion);
        newQuestion.remove();
        unitOfWorkService.registerChanged(newQuestion, unitOfWork);
        unitOfWorkService.registerEvent(new DeleteQuestionEvent(newQuestion.getQuestionCourse().getCourseAggregateId()), unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateQuestionTopics(UpdateQuestionTopicsCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Question oldQuestion = (Question) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuestionAggregateId(), unitOfWork);
        Question newQuestion = questionFactory.createQuestionFromExisting(oldQuestion);
        newQuestion.setQuestionTopics(command.getTopics());
        unitOfWorkService.registerChanged(newQuestion, unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<QuestionDto> findQuestionsByTopicIds(FindQuestionsByTopicIdsCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        List<Integer> topicIds = command.getTopicIds();
        Set<Integer> questionAggregateIds = questionRepository.findAll().stream()
                .filter(q -> {
                    for (QuestionTopic qt : q.getQuestionTopics()) {
                        if (topicIds.contains(qt.getTopicAggregateId())) {
                            return true;
                        }
                    }
                    return false;
                })
                .map(Question::getAggregateId)
                .collect(Collectors.toSet());
        return questionAggregateIds.stream()
                .map(id -> (Question) unitOfWorkService.aggregateLoadAndRegisterRead(id, unitOfWork))
                .map(QuestionDto::new)
                .collect(Collectors.toList());

    }

    /************************************************
     * EVENT PROCESSING
     ************************************************/

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuestionDto updateTopic(UpdateTopicCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer topicAggregateId = command.getTopicAggregateId();
        Long aggregateVersion = command.getAggregateVersion();
        Question oldQuestion = (Question) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuestionAggregateId(), unitOfWork);
        Question newQuestion = questionFactory.createQuestionFromExisting(oldQuestion);

        QuestionTopic questionTopic = newQuestion.findTopic(topicAggregateId);
        /*
         * if(questionTopic != null &&
         * questionTopic.getAggregateId().equals(topicAggregateId) &&
         * questionTopic.getVersion() >= aggregateVersion) {
         * return null;
         * }
         */
        questionTopic.setTopicName(command.getTopicName());
        questionTopic.setTopicVersion(aggregateVersion);
        unitOfWorkService.registerChanged(newQuestion, unitOfWork);
        return new QuestionDto(newQuestion);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public QuestionDto removeTopic(RemoveTopicCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer topicAggregateId = command.getTopicAggregateId();
        Long aggregateVersion = command.getAggregateVersion();
        Question oldQuestion = (Question) unitOfWorkService.aggregateLoadAndRegisterRead(command.getQuestionAggregateId(), unitOfWork);
        Question newQuestion = questionFactory.createQuestionFromExisting(oldQuestion);

        QuestionTopic questionTopic = newQuestion.findTopic(topicAggregateId);
        if (questionTopic != null && questionTopic.getTopicAggregateId().equals(topicAggregateId)
                && questionTopic.getTopicVersion() >= aggregateVersion) {
            return null;
        }
        if (questionTopic != null) {
            questionTopic.setState(Aggregate.AggregateState.INACTIVE);
        }
        unitOfWorkService.registerChanged(newQuestion, unitOfWork);
        return new QuestionDto(newQuestion);
    }

}
