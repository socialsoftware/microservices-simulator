package pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.topic.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.topic.CreateTopicCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.topic.DeleteTopicCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.topic.GetTopicByIdCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.topic.GetTopicsByCourseIdCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.topic.UpdateTopicCommand;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DeleteTopicEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.UpdateTopicEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.topic.aggregate.Topic;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.topic.aggregate.TopicCourse;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.topic.aggregate.TopicCustomRepository;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.topic.aggregate.TopicDto;
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.topic.aggregate.TopicFactory;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class TopicService {

    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;

    @Autowired
    private TopicFactory topicFactory;

    private final UnitOfWorkService<UnitOfWork> unitOfWorkService;
    private final TopicCustomRepository topicRepository;

    public TopicService(UnitOfWorkService unitOfWorkService, TopicCustomRepository topicRepository) {
        this.unitOfWorkService = unitOfWorkService;
        this.topicRepository = topicRepository;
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
    public TopicDto createTopic(CreateTopicCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Topic topic = topicFactory.createTopic(aggregateIdGeneratorService.getNewAggregateId(),
                command.getTopicDto().getName(), command.getCourse());
        unitOfWorkService.registerChanged(topic, unitOfWork);
        return topicFactory.createTopicDto(topic);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateTopic(UpdateTopicCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        TopicDto topicDto = command.getTopicDto();
        Topic oldTopic = (Topic) unitOfWorkService.aggregateLoadAndRegisterRead(topicDto.getAggregateId(), unitOfWork);
        Topic newTopic = topicFactory.createTopicCopy(oldTopic);
        newTopic.setName(topicDto.getName());
        unitOfWorkService.registerChanged(newTopic, unitOfWork);
        unitOfWorkService.registerEvent(new UpdateTopicEvent(newTopic.getAggregateId(), newTopic.getName()), unitOfWork);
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

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<TopicDto> getTopicsByCourseId(GetTopicsByCourseIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return topicRepository.findTopicIdsByCourseId(command.getCourseAggregateId()).stream()
                .map(aggregateId -> (Topic) unitOfWorkService.aggregateLoadAndRegisterRead(aggregateId, unitOfWork))
                .map(t -> topicFactory.createTopicDto(t))
                .collect(Collectors.toList());
    }
}
