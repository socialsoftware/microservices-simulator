package pt.ulisboa.tecnico.socialsoftware.quizzesfull.sagas.execution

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
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.execution.AnonymizeStudentInExecutionCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.execution.CreateExecutionCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.execution.DeleteExecutionCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.execution.DisenrollStudentFromExecutionCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.execution.EnrollStudentInExecutionCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.execution.GetExecutionByIdCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.execution.GetStudentByExecutionIdAndUserIdCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.execution.UpdateExecutionCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.execution.UpdateStudentNameInExecutionCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.commands.user.CreateUserCommand
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DeleteCourseExecutionEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DisenrollStudentFromCourseExecutionEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.exception.QuizzesFullErrorMessage
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.exception.QuizzesFullException
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.execution.aggregate.ExecutionCourse
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.user.aggregate.UserDto

@DataJpaTest
@Transactional
@Import(LocalBeanConfiguration)
class ExecutionServiceTest extends QuizzesFullSpockTest {

    @TestConfiguration
    static class LocalBeanConfiguration extends BeanConfigurationSagas {}

    public static final String ACRONYM_2 = "DS01"
    public static final String ACADEMIC_TERM_2 = "2nd Semester 2024/2025"
    public static final String USER_USERNAME_2 = "janedoe"
    public static final String NEW_NAME = "John Updated"

    @Autowired
    EventService eventService

    def "createExecution: persisted and readable through a fresh UnitOfWork"() {
        // Spec: plan.md §4 Execution — CreateExecution postconditions
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)

        when:
        def dto = executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_1, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))

        then: 'read back through a second, fresh UnitOfWork'
        def readBack = executionService.getExecutionById(new GetExecutionByIdCommand(
                unitOfWorkService.createUnitOfWork("check"), ServiceMapping.EXECUTION.serviceName, dto.aggregateId))
        readBack.acronym == ACRONYM_1
        readBack.academicTerm == ACADEMIC_TERM_1
        readBack.courseId == courseDto.aggregateId
    }

    def "createExecution: NO_DUPLICATE_COURSE_EXECUTION violation"() {
        // Spec: plan.md §4 Execution — rule NO_DUPLICATE_COURSE_EXECUTION (P3 own-table uniqueness)
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_1, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))

        when:
        executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution2"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_1, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))

        then:
        def ex = thrown(QuizzesFullException)
        ex.errorMessage == QuizzesFullErrorMessage.NO_DUPLICATE_COURSE_EXECUTION
    }

    def "createExecution: different acronym with same academic term is allowed"() {
        // Spec: plan.md §4 Execution — rule NO_DUPLICATE_COURSE_EXECUTION, satisfying-value case
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_1, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))

        when:
        def dto = executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution2"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_2, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))

        then:
        dto.aggregateId != null
        dto.acronym == ACRONYM_2
    }

    def "getExecutionById: not found throws SimulatorException"() {
        // Spec: plan.md §4 Execution — GetExecutionById not-found path (Path A: aggregateLoadAndRegisterRead)
        when:
        executionService.getExecutionById(new GetExecutionByIdCommand(
                unitOfWorkService.createUnitOfWork("getExecutionById"), ServiceMapping.EXECUTION.serviceName, NONEXISTENT_AGGREGATE_ID))

        then:
        def ex = thrown(SimulatorException)
        ex.errorMessage == SimulatorErrorMessage.AGGREGATE_NOT_FOUND
    }

    def "updateExecution: persisted and readable through a fresh UnitOfWork"() {
        // Spec: plan.md §4 Execution — UpdateExecution postconditions
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def existing = executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_1, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))

        when:
        executionService.updateExecution(new UpdateExecutionCommand(unitOfWorkService.createUnitOfWork("updateExecution"),
                ServiceMapping.EXECUTION.serviceName, existing.aggregateId, ACRONYM_2, ACADEMIC_TERM_2))

        then: 'read back through a second, fresh UnitOfWork'
        def readBack = executionService.getExecutionById(new GetExecutionByIdCommand(
                unitOfWorkService.createUnitOfWork("check"), ServiceMapping.EXECUTION.serviceName, existing.aggregateId))
        readBack.acronym == ACRONYM_2
        readBack.academicTerm == ACADEMIC_TERM_2
    }

    def "deleteExecution: removes execution, not found via fresh UnitOfWork"() {
        // Spec: plan.md §4 Execution — DeleteExecution postconditions (soft-delete)
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def existing = executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_1, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))

        when:
        executionService.deleteExecution(new DeleteExecutionCommand(unitOfWorkService.createUnitOfWork("deleteExecution"),
                ServiceMapping.EXECUTION.serviceName, existing.aggregateId))

        and: 'verify execution is no longer retrievable'
        executionService.getExecutionById(new GetExecutionByIdCommand(unitOfWorkService.createUnitOfWork("check"),
                ServiceMapping.EXECUTION.serviceName, existing.aggregateId))

        then:
        def ex = thrown(SimulatorException)
        ex.errorMessage == SimulatorErrorMessage.AGGREGATE_NOT_FOUND
    }

    def "enrollStudentInExecution: persisted and readable through a fresh UnitOfWork"() {
        // Spec: plan.md §4 Execution — EnrollStudentInExecution postconditions
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def executionDto = executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_1, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))
        def userDto = userService.createUser(new CreateUserCommand(unitOfWorkService.createUnitOfWork("createUser"),
                ServiceMapping.USER.serviceName, new UserDto(null, USER_NAME_1, USER_USERNAME_1, STUDENT_ROLE, false)))

        when:
        executionService.enrollStudentInExecution(new EnrollStudentInExecutionCommand(unitOfWorkService.createUnitOfWork("enrollStudentInExecution"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto))

        then: 'read back through a second, fresh UnitOfWork'
        def student = executionService.getStudentByExecutionIdAndUserId(new GetStudentByExecutionIdAndUserIdCommand(unitOfWorkService.createUnitOfWork("check"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto.aggregateId))
        student.userAggregateId == userDto.aggregateId
        student.userName == USER_NAME_1
        student.userUsername == USER_USERNAME_1
    }

    def "enrollStudentInExecution: INACTIVE_USER violation"() {
        // Spec: plan.md §4 Execution — rule INACTIVE_USER (P3 DTO-check guard)
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def executionDto = executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_1, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))
        def inactiveUserDto = new UserDto(1, USER_NAME_1, USER_USERNAME_1, STUDENT_ROLE, false)

        when:
        executionService.enrollStudentInExecution(new EnrollStudentInExecutionCommand(unitOfWorkService.createUnitOfWork("enrollStudentInExecution"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, inactiveUserDto))

        then:
        def ex = thrown(QuizzesFullException)
        ex.errorMessage == QuizzesFullErrorMessage.INACTIVE_USER
    }

    def "disenrollStudent: removes student, not found via fresh UnitOfWork"() {
        // Spec: plan.md §4 Execution — DisenrollStudent postconditions
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def executionDto = executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_1, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))
        def userDto = userService.createUser(new CreateUserCommand(unitOfWorkService.createUnitOfWork("createUser"),
                ServiceMapping.USER.serviceName, new UserDto(null, USER_NAME_1, USER_USERNAME_1, STUDENT_ROLE, false)))
        executionService.enrollStudentInExecution(new EnrollStudentInExecutionCommand(unitOfWorkService.createUnitOfWork("enrollStudentInExecution"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto))

        when:
        executionService.disenrollStudent(new DisenrollStudentFromExecutionCommand(unitOfWorkService.createUnitOfWork("disenrollStudent"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto.aggregateId))

        and: 'verify student is no longer enrolled'
        executionService.getStudentByExecutionIdAndUserId(new GetStudentByExecutionIdAndUserIdCommand(unitOfWorkService.createUnitOfWork("check"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto.aggregateId))

        then:
        def ex = thrown(QuizzesFullException)
        ex.errorMessage == QuizzesFullErrorMessage.COURSE_EXECUTION_STUDENT_NOT_FOUND
    }

    def "updateStudentNameInExecution: persisted and readable through a fresh UnitOfWork"() {
        // Spec: plan.md §4 Execution — UpdateStudentName postconditions (cached name update)
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def executionDto = executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_1, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))
        def userDto = userService.createUser(new CreateUserCommand(unitOfWorkService.createUnitOfWork("createUser"),
                ServiceMapping.USER.serviceName, new UserDto(null, USER_NAME_1, USER_USERNAME_1, STUDENT_ROLE, false)))
        executionService.enrollStudentInExecution(new EnrollStudentInExecutionCommand(unitOfWorkService.createUnitOfWork("enrollStudentInExecution"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto))

        when:
        executionService.updateStudentNameInExecution(new UpdateStudentNameInExecutionCommand(unitOfWorkService.createUnitOfWork("updateStudentNameInExecution"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto.aggregateId, NEW_NAME))

        then: 'read back through a second, fresh UnitOfWork'
        def student = executionService.getStudentByExecutionIdAndUserId(new GetStudentByExecutionIdAndUserIdCommand(unitOfWorkService.createUnitOfWork("check"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto.aggregateId))
        student.userName == NEW_NAME
    }

    def "anonymizeStudentInExecution: name, username set to ANONYMOUS and active false, persisted and readable"() {
        // Spec: plan.md §4 Execution — AnonymizeStudent postconditions (cached anonymization)
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def executionDto = executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_1, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))
        def userDto = userService.createUser(new CreateUserCommand(unitOfWorkService.createUnitOfWork("createUser"),
                ServiceMapping.USER.serviceName, new UserDto(null, USER_NAME_1, USER_USERNAME_1, STUDENT_ROLE, false)))
        executionService.enrollStudentInExecution(new EnrollStudentInExecutionCommand(unitOfWorkService.createUnitOfWork("enrollStudentInExecution"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto))

        when:
        executionService.anonymizeStudentInExecution(new AnonymizeStudentInExecutionCommand(unitOfWorkService.createUnitOfWork("anonymizeStudentInExecution"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto.aggregateId))

        then: 'read back through a second, fresh UnitOfWork'
        def student = executionService.getStudentByExecutionIdAndUserId(new GetStudentByExecutionIdAndUserIdCommand(unitOfWorkService.createUnitOfWork("check"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto.aggregateId))
        student.userName == "ANONYMOUS"
        student.userUsername == "ANONYMOUS"
        student.active == false
    }

    def "getStudentByExecutionIdAndUserId: execution not found throws SimulatorException"() {
        // Spec: plan.md §4 Execution — GetStudentByExecutionIdAndUserId not-found path
        //       (Path A: aggregateLoadAndRegisterRead on executionAggregateId)
        when:
        executionService.getStudentByExecutionIdAndUserId(new GetStudentByExecutionIdAndUserIdCommand(unitOfWorkService.createUnitOfWork("getStudentByExecutionIdAndUserId"),
                ServiceMapping.EXECUTION.serviceName, NONEXISTENT_AGGREGATE_ID, 1))

        then:
        def ex = thrown(SimulatorException)
        ex.errorMessage == SimulatorErrorMessage.AGGREGATE_NOT_FOUND
    }

    def "getStudentByExecutionIdAndUserId: student not enrolled throws QuizzesFullException"() {
        // Spec: plan.md §4 Execution — GetStudentByExecutionIdAndUserId not-found path
        //       (Path B: COURSE_EXECUTION_STUDENT_NOT_FOUND when student is absent from the collection)
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def executionDto = executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_1, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))

        when:
        executionService.getStudentByExecutionIdAndUserId(new GetStudentByExecutionIdAndUserIdCommand(unitOfWorkService.createUnitOfWork("getStudentByExecutionIdAndUserId"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, 1))

        then:
        def ex = thrown(QuizzesFullException)
        ex.errorMessage == QuizzesFullErrorMessage.COURSE_EXECUTION_STUDENT_NOT_FOUND
    }

    def "deleteExecution publishes DeleteCourseExecutionEvent with correct payload"() {
        // Spec: plan.md §4 Execution — events published by DeleteExecution
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def executionDto = createExecution(courseDto.aggregateId, ACRONYM_1, ACADEMIC_TERM_1)

        when:
        executionService.deleteExecution(new DeleteExecutionCommand(unitOfWorkService.createUnitOfWork("deleteExecution"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId))

        then:
        def events = eventService.getAllEvents().findAll { it instanceof DeleteCourseExecutionEvent }
        events.size() == 1
        def event = events[0] as DeleteCourseExecutionEvent
        event.publisherAggregateId == executionDto.aggregateId
    }

    def "disenrollStudent publishes DisenrollStudentFromCourseExecutionEvent with correct payload"() {
        // Spec: plan.md §4 Execution — events published by DisenrollStudent
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def executionDto = createExecution(courseDto.aggregateId, ACRONYM_1, ACADEMIC_TERM_1)
        def userDto = createUser(USER_NAME_1, USER_USERNAME_1, STUDENT_ROLE)
        executionFunctionalities.enrollStudentInExecution(executionDto.aggregateId, userDto.aggregateId)

        when:
        executionService.disenrollStudent(new DisenrollStudentFromExecutionCommand(unitOfWorkService.createUnitOfWork("disenrollStudent"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto.aggregateId))

        then:
        def events = eventService.getAllEvents().findAll { it instanceof DisenrollStudentFromCourseExecutionEvent }
        events.size() == 1
        def event = events[0] as DisenrollStudentFromCourseExecutionEvent
        event.publisherAggregateId == executionDto.aggregateId
        event.userId == userDto.aggregateId
    }

    def "createExecution does not publish any event"() {
        // Negative case: CreateExecution has no events-published entry in plan.md §4 Execution
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def countBefore = eventService.getAllEvents().size()

        when:
        createExecution(courseDto.aggregateId, ACRONYM_1, ACADEMIC_TERM_1)

        then:
        eventService.getAllEvents().size() == countBefore
    }

    def "removeStudentFromExecutionByEvent: removes student, not found via fresh UnitOfWork"() {
        // Spec: plan.md §4 Execution — RemoveStudentFromExecutionByEvent postconditions
        // Event-driven only (DeleteUserEvent handler) — no not-found path reachable through any
        // legitimate caller.
        given:
        def courseDto = createCourse(COURSE_NAME_1, COURSE_TYPE_TECNICO)
        def executionDto = executionService.createExecution(new CreateExecutionCommand(unitOfWorkService.createUnitOfWork("createExecution"),
                ServiceMapping.EXECUTION.serviceName, ACRONYM_1, ACADEMIC_TERM_1, new ExecutionCourse(courseDto)))
        def userDto = userService.createUser(new CreateUserCommand(unitOfWorkService.createUnitOfWork("createUser"),
                ServiceMapping.USER.serviceName, new UserDto(null, USER_NAME_1, USER_USERNAME_1, STUDENT_ROLE, false)))
        executionService.enrollStudentInExecution(new EnrollStudentInExecutionCommand(unitOfWorkService.createUnitOfWork("enrollStudentInExecution"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto))

        when:
        executionService.removeStudentFromExecutionByEvent(executionDto.aggregateId, userDto.aggregateId,
                unitOfWorkService.createUnitOfWork("removeStudentFromExecutionByEvent"))

        and: 'verify student is no longer enrolled'
        executionService.getStudentByExecutionIdAndUserId(new GetStudentByExecutionIdAndUserIdCommand(unitOfWorkService.createUnitOfWork("check"),
                ServiceMapping.EXECUTION.serviceName, executionDto.aggregateId, userDto.aggregateId))

        then:
        def ex = thrown(QuizzesFullException)
        ex.errorMessage == QuizzesFullErrorMessage.COURSE_EXECUTION_STUDENT_NOT_FOUND
    }
}
