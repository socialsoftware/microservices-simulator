package pt.ulisboa.tecnico.socialsoftware.quizzesfull.sagas.topic

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Import
import org.springframework.transaction.annotation.Transactional
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorErrorMessage
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventService
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.BeanConfigurationSagas
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.QuizzesFullSpockTest
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.ServiceMapping
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.topic.CreateTopicCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.topic.DeleteTopicCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.topic.GetTopicByIdCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.topic.UpdateTopicCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DeleteTopicEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.UpdateTopicEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.topic.aggregate.TopicCourse
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.topic.aggregate.TopicDto

@DataJpaTest
@Transactional
@Import(LocalBeanConfiguration)
class TopicServiceTest extends QuizzesFullSpockTest {

    @TestConfiguration
    static class LocalBeanConfiguration extends BeanConfigurationSagas {}

    public static final String TOPIC_NAME_1 = "Algorithms"
    public static final String TOPIC_NAME_UPDATED = "Advanced Algorithms"

    @Autowired
    EventService eventService

    def "createTopic: persisted and readable through a fresh UnitOfWork"() {
        // Spec: plan.md §3 Topic — CreateTopic postconditions
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def input = new TopicDto()
        input.name = TOPIC_NAME_1

        when:
        def dto = topicService.createTopic(new CreateTopicCommand(unitOfWorkService.createUnitOfWork("createTopic"),
                ServiceMapping.TOPIC.serviceName, input, new TopicCourse(courseDto)))

        then: 'read back through a second, fresh UnitOfWork'
        def readBack = topicService.getTopicById(new GetTopicByIdCommand(unitOfWorkService.createUnitOfWork("check"),
                ServiceMapping.TOPIC.serviceName, dto.aggregateId))
        readBack.name == TOPIC_NAME_1
        readBack.courseId == courseDto.aggregateId
    }

    def "getTopicById: not found throws SimulatorException"() {
        // Spec: plan.md §3 Topic — GetTopicById not-found path (Path A: aggregateLoadAndRegisterRead)
        when:
        topicService.getTopicById(new GetTopicByIdCommand(unitOfWorkService.createUnitOfWork("getTopicById"),
                ServiceMapping.TOPIC.serviceName, NONEXISTENT_AGGREGATE_ID))

        then:
        def ex = thrown(SimulatorException)
        ex.errorMessage == SimulatorErrorMessage.AGGREGATE_NOT_FOUND
    }

    def "updateTopic: persisted and readable through a fresh UnitOfWork"() {
        // Spec: plan.md §3 Topic — UpdateTopic postconditions
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def existing = createTopic(courseDto.aggregateId, TOPIC_NAME_1)
        def update = new TopicDto()
        update.aggregateId = existing.aggregateId
        update.name = TOPIC_NAME_UPDATED

        when:
        topicService.updateTopic(new UpdateTopicCommand(unitOfWorkService.createUnitOfWork("updateTopic"),
                ServiceMapping.TOPIC.serviceName, update))

        then: 'read back through a second, fresh UnitOfWork'
        def readBack = topicService.getTopicById(new GetTopicByIdCommand(unitOfWorkService.createUnitOfWork("check"),
                ServiceMapping.TOPIC.serviceName, existing.aggregateId))
        readBack.name == TOPIC_NAME_UPDATED
    }

    def "deleteTopic: removes topic, not found via fresh UnitOfWork"() {
        // Spec: plan.md §3 Topic — DeleteTopic postconditions (soft-delete)
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def existing = createTopic(courseDto.aggregateId, TOPIC_NAME_1)

        when:
        topicService.deleteTopic(new DeleteTopicCommand(unitOfWorkService.createUnitOfWork("deleteTopic"),
                ServiceMapping.TOPIC.serviceName, existing.aggregateId))

        and: 'verify topic is no longer retrievable'
        topicService.getTopicById(new GetTopicByIdCommand(unitOfWorkService.createUnitOfWork("check"),
                ServiceMapping.TOPIC.serviceName, existing.aggregateId))

        then:
        def ex = thrown(SimulatorException)
        ex.errorMessage == SimulatorErrorMessage.AGGREGATE_NOT_FOUND
    }

    def "updateTopic publishes UpdateTopicEvent with correct payload"() {
        // Spec: plan.md §3 Topic — events published by UpdateTopic
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def topic = createTopic(courseDto.aggregateId, TOPIC_NAME_1)
        def update = new TopicDto()
        update.aggregateId = topic.aggregateId
        update.name = TOPIC_NAME_UPDATED

        when:
        topicService.updateTopic(new UpdateTopicCommand(unitOfWorkService.createUnitOfWork("updateTopic"),
                ServiceMapping.TOPIC.serviceName, update))

        then:
        def events = eventService.getAllEvents().findAll { it instanceof UpdateTopicEvent }
        events.size() == 1
        def event = events[0] as UpdateTopicEvent
        event.publisherAggregateId == topic.aggregateId
        event.topicName == TOPIC_NAME_UPDATED
    }

    def "deleteTopic publishes DeleteTopicEvent with correct payload"() {
        // Spec: plan.md §3 Topic — events published by DeleteTopic
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def topic = createTopic(courseDto.aggregateId, TOPIC_NAME_1)

        when:
        topicService.deleteTopic(new DeleteTopicCommand(unitOfWorkService.createUnitOfWork("deleteTopic"),
                ServiceMapping.TOPIC.serviceName, topic.aggregateId))

        then:
        def events = eventService.getAllEvents().findAll { it instanceof DeleteTopicEvent }
        events.size() == 1
        def event = events[0] as DeleteTopicEvent
        event.publisherAggregateId == topic.aggregateId
    }

    def "createTopic does not publish any event"() {
        // Negative case: CreateTopic has no events-published entry in plan.md §3 Topic
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def input = new TopicDto()
        input.name = TOPIC_NAME_1
        def countBefore = eventService.getAllEvents().size()

        when:
        topicService.createTopic(new CreateTopicCommand(unitOfWorkService.createUnitOfWork("createTopic"),
                ServiceMapping.TOPIC.serviceName, input, new TopicCourse(courseDto)))

        then:
        eventService.getAllEvents().size() == countBefore
    }
}
