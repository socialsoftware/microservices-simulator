package pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.topic.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.topic.CreateTopicCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.topic.DeleteTopicCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.topic.GetTopicByIdCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.topic.GetTopicsByCourseCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.commands.topic.UpdateTopicCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.DeleteTopicEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.events.UpdateTopicEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.topic.aggregate.Topic;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.topic.aggregate.TopicCustomRepository;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.topic.aggregate.TopicDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull2.microservices.topic.aggregate.TopicFactory;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class TopicService {
    private final TopicCustomRepository topicCustomRepository;
    private final TopicFactory topicFactory;
    private final UnitOfWorkService unitOfWorkService;
    private final AggregateIdGeneratorService aggregateIdGeneratorService;

    public TopicService(TopicCustomRepository topicCustomRepository,
                        TopicFactory topicFactory,
                        UnitOfWorkService unitOfWorkService,
                        AggregateIdGeneratorService aggregateIdGeneratorService) {
        this.topicCustomRepository = topicCustomRepository;
        this.topicFactory = topicFactory;
        this.unitOfWorkService = unitOfWorkService;
        this.aggregateIdGeneratorService = aggregateIdGeneratorService;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TopicDto getTopicById(GetTopicByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return topicFactory.createTopicDto(
                (Topic) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTopicAggregateId(), unitOfWork));
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<TopicDto> getTopicsByCourse(GetTopicsByCourseCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return topicCustomRepository.findTopicIdsByCourse(command.getCourseAggregateId()).stream()
                .map(topicAggregateId -> topicFactory.createTopicDto(
                        (Topic) unitOfWorkService.aggregateLoadAndRegisterRead(topicAggregateId, unitOfWork)))
                .collect(Collectors.toList());
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TopicDto createTopic(CreateTopicCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        TopicDto topicDto = command.getTopicDto();
        Integer aggregateId = aggregateIdGeneratorService.getNewAggregateId();
        Topic topic = topicFactory.createTopic(aggregateId, topicDto.getName(),
                topicDto.getCourseAggregateId());

        unitOfWorkService.registerChanged(topic, unitOfWork);
        return topicFactory.createTopicDto(topic);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateTopic(UpdateTopicCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Topic oldTopic = (Topic) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTopicAggregateId(), unitOfWork);
        Topic newTopic = topicFactory.createTopicCopy(oldTopic);

        newTopic.setName(command.getName());

        unitOfWorkService.registerChanged(newTopic, unitOfWork);
        unitOfWorkService.registerEvent(
                new UpdateTopicEvent(newTopic.getAggregateId(), newTopic.getName()), unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void deleteTopic(DeleteTopicCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Topic oldTopic = (Topic) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTopicAggregateId(), unitOfWork);
        Topic newTopic = topicFactory.createTopicCopy(oldTopic);

        newTopic.remove();

        unitOfWorkService.registerChanged(newTopic, unitOfWork);
        unitOfWorkService.registerEvent(new DeleteTopicEvent(newTopic.getAggregateId()), unitOfWork);
    }
}
