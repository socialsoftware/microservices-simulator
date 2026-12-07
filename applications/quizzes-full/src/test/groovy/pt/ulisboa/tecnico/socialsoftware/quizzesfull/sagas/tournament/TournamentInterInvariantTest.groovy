package pt.ulisboa.tecnico.socialsoftware.quizzesfull.sagas.tournament

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Import
import org.springframework.transaction.annotation.Transactional
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate.AggregateState
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventPoller
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.BeanConfigurationSagas
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.AnonymizeStudentEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DeleteCourseExecutionEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DeleteTopicEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.DeleteUserEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.InvalidateQuizEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.QuizAnswerQuestionAnswerEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.UpdateStudentNameEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.events.UpdateTopicEvent
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.topic.aggregate.TopicDto
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.microservices.tournament.aggregate.Tournament
import pt.ulisboa.tecnico.socialsoftware.quizzesfull.sagas.InterInvariantTestBase

// T3 — Subscription (Inter-Invariant): consumer-side event handling for Tournament's subscribed
// events (CREATOR_EXISTS/PARTICIPANT_EXISTS, TOPIC_EXISTS, COURSE_EXECUTION_EXISTS, QUIZ_EXISTS,
// QUIZ_ANSWER_EXISTS). Producer-side event-store assertions are owned by UserServiceTest
// (DeleteUserEvent, UpdateStudentNameEvent, AnonymizeStudentEvent), TopicServiceTest
// (UpdateTopicEvent, DeleteTopicEvent), ExecutionServiceTest (DeleteCourseExecutionEvent),
// QuizServiceTest (InvalidateQuizEvent), and QuizAnswerServiceTest
// (QuizAnswerQuestionAnswerEvent) — not this file.
@DataJpaTest
@Transactional
@Import(LocalBeanConfiguration)
class TournamentInterInvariantTest extends InterInvariantTestBase {

    @TestConfiguration
    static class LocalBeanConfiguration extends BeanConfigurationSagas {}

    @Autowired
    EventPoller eventPoller

    Integer creatorId

    def setup() {
        buildFixture([Stage.TOURNAMENT] as Set)
        creatorId = userId   // semantic alias for tournament-creator role
    }

    // ─── CREATOR_EXISTS / PARTICIPANT_EXISTS — DeleteUserEvent ────────────────

    def "tournament deletes self on DeleteUserEvent for creator"() {
        when: 'creator is deleted, publishing DeleteUserEvent'
        userFunctionalities.deleteUser(creatorId)

        and: 'tournament polls for delete user events'
        eventPoller.poll(Tournament, DeleteUserEvent)

        and: 'attempt to load the now-deleted tournament'
        loadForCheck(tournamentId, Tournament)

        then:
        thrown(SimulatorException)
    }

    def "tournament ignores DeleteUserEvent for unrelated user"() {
        given:
        def unrelated = createUser(USER_NAME_2, "janedoe", STUDENT_ROLE)

        when: 'unrelated user is deleted'
        userFunctionalities.deleteUser(unrelated.aggregateId)

        and: 'tournament polls for delete user events'
        eventPoller.poll(Tournament, DeleteUserEvent)

        then: 'tournament is still active'
        def unchanged = loadForCheck(tournamentId, Tournament)
        unchanged.state == AggregateState.ACTIVE
    }

    // ─── CREATOR_EXISTS / PARTICIPANT_EXISTS — UpdateStudentNameEvent ─────────

    def "tournament updates creatorName on UpdateStudentNameEvent for creator"() {
        when: 'creator name is updated, publishing UpdateStudentNameEvent'
        userFunctionalities.updateUserName(creatorId, USER_NAME_2)

        and: 'tournament polls for update student name events'
        eventPoller.poll(Tournament, UpdateStudentNameEvent)

        then: 'cached creator name in tournament is updated'
        def updated = loadForCheck(tournamentId, Tournament)
        updated.creatorName == USER_NAME_2
    }

    def "tournament ignores UpdateStudentNameEvent for unrelated user"() {
        given:
        def unrelated = createUser(USER_NAME_2, "janedoe", STUDENT_ROLE)

        when: 'unrelated user name is updated'
        userFunctionalities.updateUserName(unrelated.aggregateId, "New Name")

        and: 'tournament polls for update student name events'
        eventPoller.poll(Tournament, UpdateStudentNameEvent)

        then: 'creator name in tournament is unchanged'
        def unchanged = loadForCheck(tournamentId, Tournament)
        unchanged.creatorName == USER_NAME_1
    }

    // ─── CREATOR_EXISTS / PARTICIPANT_EXISTS — AnonymizeStudentEvent ──────────

    def "tournament anonymizes creator on AnonymizeStudentEvent for creator"() {
        when: 'creator is anonymized, publishing AnonymizeStudentEvent'
        userFunctionalities.anonymizeUser(creatorId)

        and: 'tournament polls for anonymize student events'
        eventPoller.poll(Tournament, AnonymizeStudentEvent)

        then: 'cached creator name and username in tournament are anonymized'
        def updated = loadForCheck(tournamentId, Tournament)
        updated.creatorName == "ANONYMOUS"
        updated.creatorUsername == "ANONYMOUS"
    }

    def "tournament ignores AnonymizeStudentEvent for unrelated user"() {
        given:
        def unrelated = createUser(USER_NAME_2, "janedoe", STUDENT_ROLE)

        when: 'unrelated user is anonymized'
        userFunctionalities.anonymizeUser(unrelated.aggregateId)

        and: 'tournament polls for anonymize student events'
        eventPoller.poll(Tournament, AnonymizeStudentEvent)

        then: 'creator name and username in tournament are unchanged'
        def unchanged = loadForCheck(tournamentId, Tournament)
        unchanged.creatorName == USER_NAME_1
        unchanged.creatorUsername == USER_USERNAME_1
    }

    // ─── TOPIC_EXISTS — UpdateTopicEvent ─────────────────────────────────────

    def "tournament updates topicName on UpdateTopicEvent"() {
        when: 'topic name is updated, publishing UpdateTopicEvent'
        def topicDto = new TopicDto()
        topicDto.aggregateId = topicId
        topicDto.name = "Updated Topic"
        topicFunctionalities.updateTopic(topicDto)

        and: 'tournament polls for update topic events'
        eventPoller.poll(Tournament, UpdateTopicEvent)

        then: 'cached topic name in tournament is updated'
        def updated = loadForCheck(tournamentId, Tournament)
        updated.topics.any { it.topicAggregateId == topicId && it.topicName == "Updated Topic" }
    }

    def "tournament ignores UpdateTopicEvent for unrelated topic"() {
        given:
        def topic2 = createTopic(courseId, "Topic B")

        when: 'unrelated topic name is updated'
        def topicDto = new TopicDto()
        topicDto.aggregateId = topic2.aggregateId
        topicDto.name = "Updated B"
        topicFunctionalities.updateTopic(topicDto)

        and: 'tournament polls for update topic events'
        eventPoller.poll(Tournament, UpdateTopicEvent)

        then: 'tournament topic name is unchanged'
        def unchanged = loadForCheck(tournamentId, Tournament)
        unchanged.topics.any { it.topicAggregateId == topicId && it.topicName == "Topic A" }
    }

    // ─── TOPIC_EXISTS — DeleteTopicEvent ─────────────────────────────────────

    def "tournament removes topic on DeleteTopicEvent"() {
        when: 'topic is deleted, publishing DeleteTopicEvent'
        topicFunctionalities.deleteTopic(topicId)

        and: 'tournament polls for delete topic events'
        eventPoller.poll(Tournament, DeleteTopicEvent)

        then: 'topic is removed from tournament'
        def updated = loadForCheck(tournamentId, Tournament)
        updated.topics.every { it.topicAggregateId != topicId }
    }

    def "tournament ignores DeleteTopicEvent for unrelated topic"() {
        given:
        def topic2 = createTopic(courseId, "Topic B")

        when: 'unrelated topic is deleted'
        topicFunctionalities.deleteTopic(topic2.aggregateId)

        and: 'tournament polls for delete topic events'
        eventPoller.poll(Tournament, DeleteTopicEvent)

        then: 'tournament still contains its topic'
        def unchanged = loadForCheck(tournamentId, Tournament)
        unchanged.topics.any { it.topicAggregateId == topicId }
    }

    // ─── COURSE_EXECUTION_EXISTS — DeleteCourseExecutionEvent ─────────────────

    def "tournament deletes self on DeleteCourseExecutionEvent"() {
        when: 'execution is deleted, publishing DeleteCourseExecutionEvent'
        executionFunctionalities.deleteExecution(executionId)

        and: 'tournament polls for delete course execution events'
        eventPoller.poll(Tournament, DeleteCourseExecutionEvent)

        and: 'attempt to load the now-deleted tournament'
        loadForCheck(tournamentId, Tournament)

        then:
        thrown(SimulatorException)
    }

    def "tournament ignores DeleteCourseExecutionEvent for unrelated execution"() {
        given:
        def execution2 = createExecution(courseId, "SE2025", "2nd Semester 2024")

        when: 'unrelated execution is deleted'
        executionFunctionalities.deleteExecution(execution2.aggregateId)

        and: 'tournament polls for delete course execution events'
        eventPoller.poll(Tournament, DeleteCourseExecutionEvent)

        then: 'tournament is still active'
        def unchanged = loadForCheck(tournamentId, Tournament)
        unchanged.state == AggregateState.ACTIVE
    }

    // ─── QUIZ_EXISTS — InvalidateQuizEvent ───────────────────────────────────

    def "tournament deletes self on InvalidateQuizEvent"() {
        given:
        def quizId = tournamentFunctionalities.getTournamentById(tournamentId).quizAggregateId

        when: 'tournament quiz is invalidated, publishing InvalidateQuizEvent'
        quizFunctionalities.invalidateQuizByEvent(quizId)

        and: 'tournament polls for invalidate quiz events'
        eventPoller.poll(Tournament, InvalidateQuizEvent)

        and: 'attempt to load the now-deleted tournament'
        loadForCheck(tournamentId, Tournament)

        then:
        thrown(SimulatorException)
    }

    def "tournament ignores InvalidateQuizEvent for unrelated quiz"() {
        given:
        def quiz2 = createQuiz(executionId, [questionId])

        when: 'unrelated quiz is invalidated'
        quizFunctionalities.invalidateQuizByEvent(quiz2.aggregateId)

        and: 'tournament polls for invalidate quiz events'
        eventPoller.poll(Tournament, InvalidateQuizEvent)

        then: 'tournament is still active'
        def unchanged = loadForCheck(tournamentId, Tournament)
        unchanged.state == AggregateState.ACTIVE
    }

    // ─── QUIZ_ANSWER_EXISTS — QuizAnswerQuestionAnswerEvent ───────────────────

    private Integer prepareTournamentReadyForSolveQuiz() {
        def tournament = createStartedTournament(executionId, creatorId, [topicId], 1)
        addParticipantEnrolledBeforeStart(tournament.aggregateId, creatorId, tournament.startTime)
        return tournament.aggregateId
    }

    def "tournament updates participantAnswer on QuizAnswerQuestionAnswerEvent for linked participant"() {
        given: 'creator is added as participant and a quiz answer is linked on a started tournament'
        def readyTournamentId = prepareTournamentReadyForSolveQuiz()
        def tournamentDto = tournamentFunctionalities.getTournamentById(readyTournamentId)
        def quizAnswer = createQuizAnswer(tournamentDto.quizAggregateId, creatorId)
        tournamentFunctionalities.solveQuiz(readyTournamentId, creatorId)

        when: 'participant answers a question, publishing QuizAnswerQuestionAnswerEvent'
        quizAnswerFunctionalities.answerQuestion(quizAnswer.aggregateId, questionId, 1, 30)

        and: 'tournament polls for quiz answer question answer events'
        eventPoller.poll(Tournament, QuizAnswerQuestionAnswerEvent)

        then: 'participant answered flag is set and answer count reflects the event'
        def updated = loadForCheck(readyTournamentId, Tournament)
        def participant = updated.participants.find { it.participantAggregateId == creatorId }
        participant != null && participant.quizAnswer.answered == true
        participant.quizAnswer.numberOfAnswered == 1
    }

    def "tournament ignores QuizAnswerQuestionAnswerEvent for unlinked quiz answer"() {
        given: 'creator is added as participant with a linked quiz answer on a started tournament'
        def readyTournamentId = prepareTournamentReadyForSolveQuiz()
        def tournamentDto = tournamentFunctionalities.getTournamentById(readyTournamentId)
        createQuizAnswer(tournamentDto.quizAggregateId, creatorId)
        tournamentFunctionalities.solveQuiz(readyTournamentId, creatorId)

        and: 'a second user creates an unlinked quiz answer'
        def user2 = createUser(USER_NAME_2, "janedoe", STUDENT_ROLE)
        executionFunctionalities.enrollStudentInExecution(executionId, user2.aggregateId)
        def quiz2 = createQuiz(executionId, [questionId])
        def quizAnswer2 = createQuizAnswer(quiz2.aggregateId, user2.aggregateId)

        when: 'second user answers a question on the unlinked quiz answer'
        quizAnswerFunctionalities.answerQuestion(quizAnswer2.aggregateId, questionId, 1, 30)

        and: 'tournament polls for quiz answer question answer events'
        eventPoller.poll(Tournament, QuizAnswerQuestionAnswerEvent)

        then: 'creator participant answer count is unchanged by the unlinked event'
        def unchanged = loadForCheck(readyTournamentId, Tournament)
        def participant = unchanged.participants.find { it.participantAggregateId == creatorId }
        participant != null && participant.quizAnswer.numberOfAnswered == 0
    }
}
