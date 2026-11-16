package pt.ulisboa.tecnico.socialsoftware.ms.notification

import org.springframework.scheduling.TaskScheduler
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor
import pt.ulisboa.tecnico.socialsoftware.ms.SpockTest

import java.time.Duration
import java.util.concurrent.ScheduledFuture

import static pt.ulisboa.tecnico.socialsoftware.ms.notification.EventHandlingFixtures.*

class EventPollingSchedulerTest extends SpockTest {

    def registry = registryFor(PingHandlers)
    def poller = Mock(EventPoller)
    def taskScheduler = Mock(TaskScheduler)
    def scheduler = new EventPollingScheduler(registry, poller, taskScheduler)

    def "start schedules one task per registered handler, every second"() {
        when:
        scheduler.start()

        then:
        2 * taskScheduler.scheduleWithFixedDelay(_, Duration.ofSeconds(1)) >> Mock(ScheduledFuture)
        scheduler.isRunning()
    }

    def "each task polls its own consumer/event pair"() {
        given:
        def tasks = []
        taskScheduler.scheduleWithFixedDelay(_, _) >> { Runnable task, Duration delay -> tasks << task; Mock(ScheduledFuture) }
        scheduler.start()

        when:
        tasks*.run()

        then:
        1 * poller.poll(SagaTestConsumer, PingEvent)
        1 * poller.poll(SagaTestConsumer, PongEvent)
    }

    def "starting twice does not schedule duplicate tasks"() {
        given:
        taskScheduler.scheduleWithFixedDelay(_, _) >> Mock(ScheduledFuture)
        scheduler.start()

        when:
        scheduler.start()

        then:
        0 * taskScheduler.scheduleWithFixedDelay(_, _)
    }

    def "stop cancels every task, and a later start schedules them again"() {
        given:
        def future = Mock(ScheduledFuture)
        taskScheduler.scheduleWithFixedDelay(_, _) >> future
        scheduler.start()

        when:
        scheduler.stop()
        scheduler.stop()

        then: 'the second stop has nothing left to cancel'
        2 * future.cancel(false)
        !scheduler.isRunning()

        when:
        scheduler.start()

        then:
        2 * taskScheduler.scheduleWithFixedDelay(_, _) >> Mock(ScheduledFuture)
    }

    def "a failing poll is logged and the task keeps running"() {
        given:
        Runnable task = null
        taskScheduler.scheduleWithFixedDelay(_, _) >> { Runnable scheduled, Duration delay -> task = task ?: scheduled; Mock(ScheduledFuture) }
        scheduler.start()

        when: 'two ticks of the same task'
        task.run()
        task.run()

        then: 'no exception escapes, so the TaskScheduler keeps the task'
        2 * poller.poll(*_) >> { throw new IllegalStateException("poll failed") }
        noExceptionThrown()
    }

    def "the scheduler endpoints start and stop the polling"() {
        given:
        def pollingScheduler = Mock(EventPollingScheduler)
        def controller = new EnableDisableEventsController()
        controller.@postProcessor = Mock(ScheduledAnnotationBeanPostProcessor)
        controller.@eventPollingScheduler = pollingScheduler

        when:
        controller.startSchedule()

        then:
        1 * pollingScheduler.start()

        when:
        controller.stopSchedule()

        then:
        1 * pollingScheduler.stop()
    }
}
