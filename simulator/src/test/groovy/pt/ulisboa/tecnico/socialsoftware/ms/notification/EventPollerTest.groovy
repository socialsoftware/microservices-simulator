package pt.ulisboa.tecnico.socialsoftware.ms.notification

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import pt.ulisboa.tecnico.socialsoftware.ms.SpockTest
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.EventSubscription
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorErrorMessage
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException

import static pt.ulisboa.tecnico.socialsoftware.ms.notification.EventHandlingFixtures.*

class EventPollerTest extends SpockTest {

    @Service
    @EventConsumer(SagaTestConsumer)
    static class RecordingHandlers {
        List calls = []
        RuntimeException failure

        @EventHandler
        void onPing(Integer consumerAggregateId, PingEvent event) {
            calls << [consumerAggregateId, event]
            if (failure) {
                throw failure
            }
        }

        @EventHandler
        void onPong(Integer consumerAggregateId, PongEvent event) {
            calls << [consumerAggregateId, event]
        }
    }

    static class TestSubscription extends EventSubscription {
        TestSubscription(Integer subscribedAggregateId, String eventType) {
            super(subscribedAggregateId, 0L, eventType)
        }
    }

    def registry = registryFor(RecordingHandlers)
    def handlers = registry.getHandler(key(SagaTestConsumer, PingEvent)).bean() as RecordingHandlers
    def reader = Mock(SubscriberAggregateReader)
    def eventService = Mock(EventService)
    def poller = new EventPoller(registry, reader, eventService)

    def logAppender = new ListAppender<ILoggingEvent>()
    def pollerLogger = LoggerFactory.getLogger(EventPoller) as Logger

    def setup() {
        logAppender.start()
        pollerLogger.addAppender(logAppender)
    }

    def cleanup() {
        pollerLogger.detachAppender(logAppender)
    }

    def warnings() {
        logAppender.list.findAll { it.level == Level.WARN }*.formattedMessage
    }

    def "each new event reaches the handler with the consumer aggregate id"() {
        given:
        def subscription = new TestSubscription(100, "PingEvent")
        def first = new PingEvent()
        def second = new PingEvent()

        when:
        poller.poll(SagaTestConsumer, PingEvent)

        then:
        1 * reader.getAggregateIds(SagaTestConsumer) >> ([1] as Set)
        1 * reader.getEventSubscriptions(SagaTestConsumer, 1) >> ([subscription] as Set)
        1 * eventService.getSubscribedEvents(subscription, PingEvent) >> [first, second]
        handlers.calls == [[1, first], [1, second]]
    }

    def "subscriptions to other event types are skipped, matched by simple name"() {
        given:
        def ping = new TestSubscription(100, "PingEvent")
        def pong = new TestSubscription(100, "PongEvent")
        reader.getAggregateIds(SagaTestConsumer) >> ([1] as Set)
        reader.getEventSubscriptions(SagaTestConsumer, 1) >> ([ping, pong] as Set)

        when:
        poller.poll(SagaTestConsumer, PongEvent)

        then:
        1 * eventService.getSubscribedEvents(pong, PongEvent) >> []
        0 * eventService.getSubscribedEvents(ping, _)
        warnings().isEmpty()
    }

    def "an aggregate without subscriptions handles nothing"() {
        given:
        reader.getAggregateIds(SagaTestConsumer) >> ([1] as Set)
        reader.getEventSubscriptions(SagaTestConsumer, 1) >> ([] as Set)

        when:
        poller.poll(SagaTestConsumer, PingEvent)

        then:
        0 * eventService._
        handlers.calls.isEmpty()
    }

    def "a handler's exception propagates unwrapped and ends the round"() {
        given:
        handlers.failure = new IllegalStateException("handler failed")
        def subscription = new TestSubscription(100, "PingEvent")
        reader.getAggregateIds(SagaTestConsumer) >> ([1, 2] as LinkedHashSet)
        reader.getEventSubscriptions(SagaTestConsumer, 1) >> ([subscription] as Set)
        eventService.getSubscribedEvents(subscription, PingEvent) >> [new PingEvent()]

        when:
        poller.poll(SagaTestConsumer, PingEvent)

        then: 'not the reflective InvocationTargetException wrapper'
        def e = thrown(IllegalStateException)
        e.message == "handler failed"

        and: 'the next aggregate is not read'
        0 * reader.getEventSubscriptions(SagaTestConsumer, 2)
    }

    def "polling a consumer/event pair without a handler fails"() {
        when:
        poller.poll(OtherConsumer, PingEvent)

        then:
        def e = thrown(SimulatorException)
        e.errorMessage == SimulatorErrorMessage.NO_HANDLER_FOUND_FOR_EVENT
        e.message.contains("OtherConsumer/PingEvent")
    }

    def "a subscription without a handler is warned about once"() {
        given:
        reader.getAggregateIds(SagaTestConsumer) >> ([1, 2] as Set)
        reader.getEventSubscriptions(SagaTestConsumer, _) >> ([new TestSubscription(100, "UnknownEvent")] as Set)

        when: 'two aggregates subscribe to it, over two polls'
        poller.poll(SagaTestConsumer, PingEvent)
        poller.poll(SagaTestConsumer, PongEvent)

        then:
        warnings() == ["SagaTestConsumer subscribes to UnknownEvent, but no @EventHandler handles it for that consumer"]
    }
}
