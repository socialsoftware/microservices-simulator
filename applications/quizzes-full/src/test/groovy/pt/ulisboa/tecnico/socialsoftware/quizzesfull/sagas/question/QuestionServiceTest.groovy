package pt.ulisboa.tecnico.socialsoftware.quizzesfull.sagas.question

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
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.question.CreateQuestionCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.question.DeleteQuestionCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.question.GetQuestionByIdCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.question.GetQuestionsByCourseExecutionIdCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.question.UpdateQuestionCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DeleteQuestionEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.UpdateQuestionEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.question.aggregate.Option
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.question.aggregate.QuestionCourse
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.question.aggregate.QuestionTopic

@DataJpaTest
@Transactional
@Import(LocalBeanConfiguration)
class QuestionServiceTest extends QuizzesFullSpockTest {

    @TestConfiguration
    static class LocalBeanConfiguration extends BeanConfigurationSagas {}

    public static final String QUESTION_TITLE_1 = "What is a sorting algorithm?"
    public static final String QUESTION_TITLE_UPDATED = "What is a searching algorithm?"
    public static final String QUESTION_CONTENT_1 = "Describe a sorting algorithm."
    public static final String QUESTION_CONTENT_UPDATED = "Describe a searching algorithm."
    public static final String TOPIC_NAME_1 = "Algorithms"
    public static final String TOPIC_NAME_2 = "Data Structures"

    @Autowired
    EventService eventService

    def "createQuestion: persisted and readable through a fresh UnitOfWork"() {
        // Spec: plan.md §5 Question — CreateQuestion postconditions
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def topicDto = createTopic(courseDto.aggregateId, TOPIC_NAME_1)
        def questionCourse = new QuestionCourse(courseDto)
        def topics = [new QuestionTopic(topicDto)] as Set
        def options = [new Option(1, 1, "Option A", true), new Option(2, 2, "Option B", false)] as Set

        when:
        def dto = questionService.createQuestion(new CreateQuestionCommand(unitOfWorkService.createUnitOfWork("createQuestion"),
                ServiceMapping.QUESTION.serviceName, QUESTION_TITLE_1, QUESTION_CONTENT_1, questionCourse, options, topics))

        then: 'read back through a second, fresh UnitOfWork'
        def readBack = questionService.getQuestionById(new GetQuestionByIdCommand(unitOfWorkService.createUnitOfWork("check"),
                ServiceMapping.QUESTION.serviceName, dto.aggregateId))
        readBack.title == QUESTION_TITLE_1
        readBack.content == QUESTION_CONTENT_1
        readBack.courseAggregateId == courseDto.aggregateId
        readBack.topicIds.contains(topicDto.aggregateId)
        readBack.creationDate != null
        readBack.optionKeys.size() == 2
    }

    def "getQuestionById: not found throws SimulatorException"() {
        // Spec: plan.md §5 Question — GetQuestionById not-found path (Path A: aggregateLoadAndRegisterRead)
        when:
        questionService.getQuestionById(new GetQuestionByIdCommand(unitOfWorkService.createUnitOfWork("getQuestionById"),
                ServiceMapping.QUESTION.serviceName, NONEXISTENT_AGGREGATE_ID))

        then:
        def ex = thrown(SimulatorException)
        ex.errorMessage == SimulatorErrorMessage.AGGREGATE_NOT_FOUND
    }

    def "updateQuestion: title and content persisted through a fresh UnitOfWork"() {
        // Spec: plan.md §5 Question — UpdateQuestion postconditions
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def topicDto = createTopic(courseDto.aggregateId, TOPIC_NAME_1)
        def existing = createQuestion(courseDto.aggregateId, [topicDto.aggregateId], QUESTION_TITLE_1, QUESTION_CONTENT_1)
        def topics = [new QuestionTopic(topicDto)] as Set

        when:
        questionService.updateQuestion(new UpdateQuestionCommand(unitOfWorkService.createUnitOfWork("updateQuestion"),
                ServiceMapping.QUESTION.serviceName, existing.aggregateId, QUESTION_TITLE_UPDATED, QUESTION_CONTENT_UPDATED, topics))

        then: 'read back through a second, fresh UnitOfWork'
        def readBack = questionService.getQuestionById(new GetQuestionByIdCommand(unitOfWorkService.createUnitOfWork("check"),
                ServiceMapping.QUESTION.serviceName, existing.aggregateId))
        readBack.title == QUESTION_TITLE_UPDATED
        readBack.content == QUESTION_CONTENT_UPDATED
    }

    def "updateQuestion: topics persisted through a fresh UnitOfWork"() {
        // Spec: plan.md §5 Question — UpdateQuestion postconditions (topic set change)
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def topicDto1 = createTopic(courseDto.aggregateId, TOPIC_NAME_1)
        def topicDto2 = createTopic(courseDto.aggregateId, TOPIC_NAME_2)
        def existing = createQuestion(courseDto.aggregateId, [topicDto1.aggregateId], QUESTION_TITLE_1, QUESTION_CONTENT_1)
        def newTopics = [new QuestionTopic(topicDto2)] as Set

        when:
        questionService.updateQuestion(new UpdateQuestionCommand(unitOfWorkService.createUnitOfWork("updateQuestion"),
                ServiceMapping.QUESTION.serviceName, existing.aggregateId, QUESTION_TITLE_1, QUESTION_CONTENT_1, newTopics))

        then: 'read back through a second, fresh UnitOfWork'
        def readBack = questionService.getQuestionById(new GetQuestionByIdCommand(unitOfWorkService.createUnitOfWork("check"),
                ServiceMapping.QUESTION.serviceName, existing.aggregateId))
        readBack.topicIds.contains(topicDto2.aggregateId)
        !readBack.topicIds.contains(topicDto1.aggregateId)
    }

    def "updateQuestion: not found throws SimulatorException"() {
        // Spec: plan.md §5 Question — UpdateQuestion not-found path (Path A: aggregateLoadAndRegisterRead)
        when:
        questionService.updateQuestion(new UpdateQuestionCommand(unitOfWorkService.createUnitOfWork("updateQuestion"),
                ServiceMapping.QUESTION.serviceName, NONEXISTENT_AGGREGATE_ID, QUESTION_TITLE_1, QUESTION_CONTENT_1, [] as Set))

        then:
        def ex = thrown(SimulatorException)
        ex.errorMessage == SimulatorErrorMessage.AGGREGATE_NOT_FOUND
    }

    def "deleteQuestion: removes question, not found via fresh UnitOfWork"() {
        // Spec: plan.md §5 Question — DeleteQuestion postconditions (soft-delete)
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def topicDto = createTopic(courseDto.aggregateId, TOPIC_NAME_1)
        def existing = createQuestion(courseDto.aggregateId, [topicDto.aggregateId], QUESTION_TITLE_1, QUESTION_CONTENT_1)

        when:
        questionService.deleteQuestion(new DeleteQuestionCommand(unitOfWorkService.createUnitOfWork("deleteQuestion"),
                ServiceMapping.QUESTION.serviceName, existing.aggregateId))

        and: 'verify question is no longer retrievable'
        questionService.getQuestionById(new GetQuestionByIdCommand(unitOfWorkService.createUnitOfWork("check"),
                ServiceMapping.QUESTION.serviceName, existing.aggregateId))

        then:
        def ex = thrown(SimulatorException)
        ex.errorMessage == SimulatorErrorMessage.AGGREGATE_NOT_FOUND
    }

    def "deleteQuestion: not found throws SimulatorException"() {
        // Spec: plan.md §5 Question — DeleteQuestion not-found path (Path A: aggregateLoadAndRegisterRead)
        when:
        questionService.deleteQuestion(new DeleteQuestionCommand(unitOfWorkService.createUnitOfWork("deleteQuestion"),
                ServiceMapping.QUESTION.serviceName, NONEXISTENT_AGGREGATE_ID))

        then:
        def ex = thrown(SimulatorException)
        ex.errorMessage == SimulatorErrorMessage.AGGREGATE_NOT_FOUND
    }

    def "getQuestionsByCourseExecutionId: course with no questions returns empty list"() {
        // Spec: plan.md §5 Question — GetQuestionsByCourseExecutionId (service param is a course aggregate id)
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)

        when:
        def result = questionService.getQuestionsByCourseExecutionId(new GetQuestionsByCourseExecutionIdCommand(
                unitOfWorkService.createUnitOfWork("getQuestionsByCourseExecutionId"),
                ServiceMapping.QUESTION.serviceName, courseDto.aggregateId))

        then:
        result.isEmpty()
    }

    def "updateQuestion publishes UpdateQuestionEvent with correct payload"() {
        // Spec: plan.md §5 Question — events published by UpdateQuestion
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def topicDto = createTopic(courseDto.aggregateId, TOPIC_NAME_1)
        def question = createQuestion(courseDto.aggregateId, [topicDto.aggregateId], QUESTION_TITLE_1, QUESTION_CONTENT_1)
        def topics = [new QuestionTopic(topicDto)] as Set

        when:
        questionService.updateQuestion(new UpdateQuestionCommand(unitOfWorkService.createUnitOfWork("updateQuestion"),
                ServiceMapping.QUESTION.serviceName, question.aggregateId, QUESTION_TITLE_UPDATED, QUESTION_CONTENT_UPDATED, topics))

        then:
        def events = eventService.getAllEvents().findAll { it instanceof UpdateQuestionEvent }
        events.size() == 1
        def event = events[0] as UpdateQuestionEvent
        event.publisherAggregateId == question.aggregateId
        event.title == QUESTION_TITLE_UPDATED
        event.content == QUESTION_CONTENT_UPDATED
    }

    def "deleteQuestion publishes DeleteQuestionEvent with correct payload"() {
        // Spec: plan.md §5 Question — events published by DeleteQuestion
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def topicDto = createTopic(courseDto.aggregateId, TOPIC_NAME_1)
        def question = createQuestion(courseDto.aggregateId, [topicDto.aggregateId], QUESTION_TITLE_1, QUESTION_CONTENT_1)

        when:
        questionService.deleteQuestion(new DeleteQuestionCommand(unitOfWorkService.createUnitOfWork("deleteQuestion"),
                ServiceMapping.QUESTION.serviceName, question.aggregateId))

        then:
        def events = eventService.getAllEvents().findAll { it instanceof DeleteQuestionEvent }
        events.size() == 1
        def event = events[0] as DeleteQuestionEvent
        event.publisherAggregateId == question.aggregateId
        event.courseAggregateId == courseDto.aggregateId
    }

    def "createQuestion does not publish any event"() {
        // Negative case: CreateQuestion has no events-published entry in plan.md §5 Question
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def topicDto = createTopic(courseDto.aggregateId, TOPIC_NAME_1)
        def questionCourse = new QuestionCourse(courseDto)
        def topics = [new QuestionTopic(topicDto)] as Set
        def options = [new Option(1, 1, "Option A", true), new Option(2, 2, "Option B", false)] as Set
        def countBefore = eventService.getAllEvents().size()

        when:
        questionService.createQuestion(new CreateQuestionCommand(unitOfWorkService.createUnitOfWork("createQuestion"),
                ServiceMapping.QUESTION.serviceName, QUESTION_TITLE_1, QUESTION_CONTENT_1, questionCourse, options, topics))

        then:
        eventService.getAllEvents().size() == countBefore
    }
}
