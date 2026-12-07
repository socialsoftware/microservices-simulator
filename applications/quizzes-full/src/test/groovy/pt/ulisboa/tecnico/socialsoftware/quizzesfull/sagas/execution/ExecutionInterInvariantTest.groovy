package pt.ulisboa.tecnico.socialsoftware.quizzesfull.sagas.execution

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Import
import org.springframework.transaction.annotation.Transactional
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventPoller
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.BeanConfigurationSagas
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.AnonymizeStudentEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DeleteUserEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.UpdateStudentNameEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.execution.aggregate.Execution
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.sagas.InterInvariantTestBase

// T3 — Subscription (Inter-Invariant): consumer-side event handling for Execution's subscribed
// events (USER_EXISTS). Producer-side event-store assertions are owned by UserServiceTest.
@DataJpaTest
@Transactional
@Import(LocalBeanConfiguration)
class ExecutionInterInvariantTest extends InterInvariantTestBase {

    @TestConfiguration
    static class LocalBeanConfiguration extends BeanConfigurationSagas {}

    @Autowired
    EventPoller eventPoller

    def setup() {
        buildFixture([Stage.ENROLLMENT] as Set)
    }

    // ─── USER_EXISTS — DeleteUserEvent ───────────────────────────────────────

    def "execution removes student on DeleteUserEvent"() {
        when: 'user is deleted, publishing DeleteUserEvent'
        userFunctionalities.deleteUser(userId)

        and: 'execution polls for delete user events'
        eventPoller.poll(Execution, DeleteUserEvent)

        then: 'student is no longer enrolled — not found'
        when:
        executionFunctionalities.getStudentByExecutionIdAndUserId(executionId, userId)
        then:
        thrown(SimulatorException)
    }

    def "execution ignores DeleteUserEvent for unrelated user"() {
        given:
        def user2 = createUser(USER_NAME_2, "janedoe", STUDENT_ROLE)

        when: 'an unrelated user is deleted'
        userFunctionalities.deleteUser(user2.aggregateId)

        and: 'execution polls for delete user events'
        eventPoller.poll(Execution, DeleteUserEvent)

        then: 'user1 is still enrolled in execution'
        executionFunctionalities.getStudentByExecutionIdAndUserId(executionId, userId) != null
    }

    // ─── USER_EXISTS — UpdateStudentNameEvent ─────────────────────────────────

    def "execution updates studentName on UpdateStudentNameEvent"() {
        when: 'user name is updated directly, publishing UpdateStudentNameEvent'
        userFunctionalities.updateUserName(userId, USER_NAME_2)

        and: 'execution polls for update student name events'
        eventPoller.poll(Execution, UpdateStudentNameEvent)

        then: 'cached student name in execution is updated'
        def student = executionFunctionalities.getStudentByExecutionIdAndUserId(executionId, userId)
        student.userName == USER_NAME_2
    }

    def "execution ignores UpdateStudentNameEvent for unrelated user"() {
        given:
        def user2 = createUser(USER_NAME_2, "janedoe", STUDENT_ROLE)

        when: 'an unrelated user name is updated'
        userFunctionalities.updateUserName(user2.aggregateId, "New Name")

        and: 'execution polls for update student name events'
        eventPoller.poll(Execution, UpdateStudentNameEvent)

        then: 'user1 cached name in execution is unchanged'
        def student = executionFunctionalities.getStudentByExecutionIdAndUserId(executionId, userId)
        student.userName == USER_NAME_1
    }

    // ─── USER_EXISTS — AnonymizeStudentEvent ──────────────────────────────────

    def "execution anonymizes student on AnonymizeStudentEvent"() {
        when: 'user is anonymized directly, publishing AnonymizeStudentEvent'
        userFunctionalities.anonymizeUser(userId)

        and: 'execution polls for anonymize student events'
        eventPoller.poll(Execution, AnonymizeStudentEvent)

        then: 'cached student data in execution is anonymized'
        def student = executionFunctionalities.getStudentByExecutionIdAndUserId(executionId, userId)
        student.userName == "ANONYMOUS"
        student.userUsername == "ANONYMOUS"
    }

    def "execution ignores AnonymizeStudentEvent for unrelated user"() {
        given:
        def user2 = createUser(USER_NAME_2, "janedoe", STUDENT_ROLE)

        when: 'an unrelated user is anonymized'
        userFunctionalities.anonymizeUser(user2.aggregateId)

        and: 'execution polls for anonymize student events'
        eventPoller.poll(Execution, AnonymizeStudentEvent)

        then: "user1's cached data in execution is unchanged"
        def student = executionFunctionalities.getStudentByExecutionIdAndUserId(executionId, userId)
        student.userName == USER_NAME_1
        student.userUsername == USER_USERNAME_1
    }
}
