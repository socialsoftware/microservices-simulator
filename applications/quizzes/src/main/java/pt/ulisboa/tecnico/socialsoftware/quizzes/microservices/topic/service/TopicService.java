package pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.topic.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.AggregateIdGeneratorService;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWork;
import pt.ulisboa.tecnico.socialsoftware.ms.transaction.unitOfWork.UnitOfWorkService;
import pt.ulisboa.tecnico.socialsoftware.quizzes.commands.topic.*;
import pt.ulisboa.tecnico.socialsoftware.quizzes.events.DeleteTopicEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzes.events.UpdateTopicEvent;
import pt.ulisboa.tecnico.socialsoftware.quizzes.microservices.topic.aggregate.*;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class TopicService {

    @Autowired
    private AggregateIdGeneratorService aggregateIdGeneratorService;

    private final TopicRepository topicRepository;

    private final UnitOfWorkService<UnitOfWork> unitOfWorkService;

    @Autowired
    private TopicFactory topicFactory;
    
    public TopicService(UnitOfWorkService unitOfWorkService, TopicRepository topicRepository) {
        this.unitOfWorkService = unitOfWorkService;
        this.topicRepository = topicRepository;
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TopicDto getTopicById(GetTopicByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        return topicFactory.createTopicDto((Topic) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTopicAggregateId(), unitOfWork));
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public TopicDto createTopic(CreateTopicCommand command) { //TODO check this
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Topic topic = topicFactory.createTopic(aggregateIdGeneratorService.getNewAggregateId(),
                command.getTopicDto().getName(), command.getCourse());
        unitOfWorkService.registerChanged(topic, unitOfWork);
        return topicFactory.createTopicDto(topic);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public List<TopicDto> findTopicsByCourseId(FindTopicsByCourseIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Integer courseAggregateId = command.getCourseAggregateId();
        return topicRepository.findAll().stream()
                .filter(t -> courseAggregateId == t.getTopicCourse().getCourseAggregateId())
                .map(Topic::getAggregateId)
                .distinct()
                .map(aggregateId -> (Topic) unitOfWorkService.aggregateLoadAndRegisterRead(aggregateId, unitOfWork))
                .map(TopicDto::new)
                .collect(Collectors.toList());
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void updateTopic(UpdateTopicCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        TopicDto topicDto = command.getTopicDto();
        Topic oldTopic = (Topic) unitOfWorkService.aggregateLoadAndRegisterRead(topicDto.getAggregateId(), unitOfWork);
        Topic newTopic = topicFactory.createTopicFromExisting(oldTopic);
        newTopic.setName(topicDto.getName());
        unitOfWorkService.registerChanged(newTopic, unitOfWork);
        unitOfWorkService.registerEvent(new UpdateTopicEvent(newTopic.getAggregateId(), newTopic.getName()), unitOfWork);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void deleteTopic(DeleteTopicCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Topic oldTopic = (Topic) unitOfWorkService.aggregateLoadAndRegisterRead(command.getTopicAggregateId(), unitOfWork);
        Topic newTopic = topicFactory.createTopicFromExisting(oldTopic);
        newTopic.remove();
        unitOfWorkService.registerChanged(newTopic, unitOfWork);
        unitOfWorkService.registerEvent(new DeleteTopicEvent(newTopic.getAggregateId()), unitOfWork);
    }
}
