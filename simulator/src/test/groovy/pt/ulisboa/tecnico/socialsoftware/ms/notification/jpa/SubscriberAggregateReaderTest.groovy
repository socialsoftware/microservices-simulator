package pt.ulisboa.tecnico.socialsoftware.ms.notification.jpa

import jakarta.persistence.EntityManager
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.AutoConfigurationPackage
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.ContextConfiguration
import pt.ulisboa.tecnico.socialsoftware.ms.SpockTest
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorErrorMessage
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventHandlingFixtures
import pt.ulisboa.tecnico.socialsoftware.ms.notification.SubscriberAggregateReader

import static pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate.AggregateState.ACTIVE
import static pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate.AggregateState.DELETED
import static pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate.AggregateState.INACTIVE

@DataJpaTest
@ActiveProfiles("test")
@ContextConfiguration(classes = ReaderTestConfiguration)
class SubscriberAggregateReaderTest extends SpockTest {

    @Configuration
    @AutoConfigurationPackage
    @EntityScan(basePackageClasses = [Aggregate, ReaderConsumer])
    @Import(SubscriberAggregateReader)
    static class ReaderTestConfiguration {}

    @Autowired
    EntityManager entityManager

    @Autowired
    SubscriberAggregateReader reader

    def persist(Aggregate... aggregates) {
        aggregates.each { entityManager.persist(it) }
        entityManager.flush()
        entityManager.clear()
    }

    def subscribedIds(Set subscriptions) {
        subscriptions*.subscribedAggregateId as Set
    }

    def "reads the ids of every subtype of an abstract consumer, once each and whatever their state"() {
        given: 'two versions of aggregate 1, and aggregates of both subtypes in every state'
        persist(new SagaReaderConsumer(1, 1L, ACTIVE, 100),
                new SagaReaderConsumer(1, 2L, ACTIVE, 101),
                new CausalReaderConsumer(2, 1L, ACTIVE, 200),
                new SagaReaderConsumer(3, 1L, INACTIVE, 300),
                new CausalReaderConsumer(4, 1L, DELETED, 400))

        expect: 'the abstract consumer sees both subtypes'
        reader.getAggregateIds(ReaderConsumer) == [1, 2, 3, 4] as Set

        and: 'a concrete consumer sees only its own rows'
        reader.getAggregateIds(SagaReaderConsumer) == [1, 3] as Set
    }

    def "the newest ACTIVE version provides the subscriptions"() {
        given:
        persist(new SagaReaderConsumer(1, 1L, ACTIVE, 100),
                new SagaReaderConsumer(1, 3L, ACTIVE, 103),
                new SagaReaderConsumer(1, 2L, ACTIVE, 102))

        expect:
        subscribedIds(reader.getEventSubscriptions(
                ReaderConsumer,
                1, EventHandlingFixtures.PingEvent)) == [103] as Set
    }

    def "an older ACTIVE version is used when the newest one is not ACTIVE"() {
        given:
        persist(
                new SagaReaderConsumer(1, 1L, ACTIVE, 100),
                new SagaReaderConsumer(1, 2L, DELETED, 102))

        expect:
        subscribedIds(reader.getEventSubscriptions(
                ReaderConsumer,
                1,
                EventHandlingFixtures.PingEvent)) == [100] as Set
    }

    def "a null version counts as the newest"() {
        given:
        persist(
                new SagaReaderConsumer(1, 5L, ACTIVE, 105),
                new SagaReaderConsumer(1, null, ACTIVE, 199))

        expect:
        subscribedIds(reader.getEventSubscriptions(
                ReaderConsumer,
                1,
                EventHandlingFixtures.PingEvent)) == [199] as Set
    }

    def "an aggregate with no ACTIVE version, or no rows at all, has no subscriptions"() {
        given:
        persist(
                new SagaReaderConsumer(1, 1L, INACTIVE, 100),
                new SagaReaderConsumer(1, 2L, DELETED, 102))

        expect:
        reader.getEventSubscriptions(
                ReaderConsumer, 1, EventHandlingFixtures.PingEvent).isEmpty()
        reader.getEventSubscriptions(
                ReaderConsumer, 42, EventHandlingFixtures.PingEvent).isEmpty()
    }

    def "only the subscriptions to the requested event type are returned, matched by simple name"() {
        given:
        persist(new CausalReaderConsumer(2, 1L, ACTIVE, 200))

        when:
        def subscriptions = reader.getEventSubscriptions(
                ReaderConsumer, 2, EventHandlingFixtures.PongEvent)

        then:
        subscriptions*.eventType == ["PongEvent"]
        subscribedIds(subscriptions) == [200] as Set
    }

    def "a consumer that is not an entity of this persistence unit fails: #method"() {
        when: 'SagaTestConsumer is an @Entity, but not one this persistence unit manages'
        call(reader)

        then:
        def e = thrown(SimulatorException)
        e.errorMessage == SimulatorErrorMessage.EVENT_CONSUMER_NOT_MANAGED
        e.message.contains("SagaTestConsumer")

        where:
        method                  | call
        "getAggregateIds"       | { SubscriberAggregateReader r -> r.getAggregateIds(EventHandlingFixtures.SagaTestConsumer) }
        "getEventSubscriptions" | { SubscriberAggregateReader r -> r.getEventSubscriptions(EventHandlingFixtures.SagaTestConsumer, 1, EventHandlingFixtures.PingEvent) }
    }
}
