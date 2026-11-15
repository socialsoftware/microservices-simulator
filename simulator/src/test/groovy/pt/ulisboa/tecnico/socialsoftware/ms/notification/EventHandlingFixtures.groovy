package pt.ulisboa.tecnico.socialsoftware.ms.notification

import jakarta.persistence.Entity
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.TransactionStatus
import org.springframework.transaction.annotation.EnableTransactionManagement
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.SimpleTransactionStatus
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Event
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.EventSubscription

class EventHandlingFixtures {

    static AnnotationConfigApplicationContext context(Class<?>... components) {
        def ctx = new AnnotationConfigApplicationContext()
        ctx.register(components)
        ctx.refresh()
        return ctx
    }

    static EventHandlerRegistry registryFor(Class<?>... components) {
        def registry = new EventHandlerRegistry(context(components))
        registry.afterSingletonsInstantiated()
        return registry
    }

    static EventHandlerKey key(Class<? extends Aggregate> consumerType, Class<? extends Event> eventType) {
        new EventHandlerKey(consumerType, eventType)
    }

    // ---- consumer aggregates ---------------------------------------------------------------

    /** Mapped abstract consumer */
    @Entity
    static abstract class TestConsumer extends Aggregate {}

    @Entity
    static class SagaTestConsumer extends TestConsumer {
        void verifyInvariants() {}

        Set<EventSubscription> getEventSubscriptions() { [] as Set }
    }

    @Entity
    static class OtherConsumer extends Aggregate {
        void verifyInvariants() {}

        Set<EventSubscription> getEventSubscriptions() { [] as Set }
    }

    /** Not an @Entity: it has no table, so it can never have subscribers. */
    static class UnmappedConsumer extends Aggregate {
        void verifyInvariants() {}

        Set<EventSubscription> getEventSubscriptions() { [] as Set }
    }

    // ---- events ----------------------------------------------------------------------------

    static class PingEvent extends Event {}

    static class PongEvent extends Event {}

    static class InheritedEvent extends Event {}

    static class TransactionalEvent extends Event {}

    static abstract class AbstractTestEvent extends Event {}

    // ---- well-formed handlers --------------------------------------------------------------

    @Service
    @EventConsumer(SagaTestConsumer)
    static class PingHandlers {
        @EventHandler
        void onPing(Integer consumerAggregateId, PingEvent event) {}

        @EventHandler
        void onPong(Integer consumerAggregateId, PongEvent event) {}

        void notAHandler(Integer consumerAggregateId, PingEvent event) {}
    }

    /** Same event as PingHandlers, on a consumer unrelated to SagaTestConsumer: allowed. */
    @Service
    @EventConsumer(OtherConsumer)
    static class OtherConsumerPingHandlers {
        @EventHandler
        void onPing(Integer consumerAggregateId, PingEvent event) {}
    }

    @Component
    @EventConsumer(SagaTestConsumer)
    static class NotAServiceComponent {
        @EventHandler
        void onPing(Integer consumerAggregateId, PingEvent event) {}
    }

    // ---- conflicting handlers --------------------------------------------------------------

    @Service
    @EventConsumer(SagaTestConsumer)
    static class DuplicatePingHandlers {
        @EventHandler
        void alsoOnPing(Integer consumerAggregateId, PingEvent event) {}
    }

    // ---- malformed handlers ----------------------------------------------------------------

    @Service
    @EventConsumer(SagaTestConsumer)
    static class NoArgumentHandlers {
        @EventHandler
        void handle() {}
    }

    @Service
    @EventConsumer(SagaTestConsumer)
    static class OnlyIdHandlers {
        @EventHandler
        void handle(Integer consumerAggregateId) {}
    }

    @Service
    @EventConsumer(SagaTestConsumer)
    static class ThreeArgumentHandlers {
        @EventHandler
        void handle(Integer consumerAggregateId, PingEvent event, String extra) {}
    }

    @Service
    @EventConsumer(SagaTestConsumer)
    static class PrimitiveIdHandlers {
        @EventHandler
        void handle(int consumerAggregateId, PingEvent event) {}
    }

    @Service
    @EventConsumer(SagaTestConsumer)
    static class ReversedArgumentHandlers {
        @EventHandler
        void handle(PingEvent event, Integer consumerAggregateId) {}
    }

    @Service
    @EventConsumer(SagaTestConsumer)
    static class BaseEventHandlers {
        @EventHandler
        void handle(Integer consumerAggregateId, Event event) {}
    }

    @Service
    @EventConsumer(SagaTestConsumer)
    static class AbstractEventHandlers {
        @EventHandler
        void handle(Integer consumerAggregateId, AbstractTestEvent event) {}
    }

    // ---- malformed consumers ---------------------------------------------------------------

    /** @EventHandler methods, but no @EventConsumer on the class. */
    @Service
    static class MissingConsumerHandlers {
        @EventHandler
        void handle(Integer consumerAggregateId, PingEvent event) {}
    }

    @Service
    @EventConsumer(Aggregate)
    static class AggregateConsumerHandlers {
        @EventHandler
        void handle(Integer consumerAggregateId, PingEvent event) {}
    }

    @Service
    @EventConsumer(UnmappedConsumer)
    static class UnmappedConsumerHandlers {
        @EventHandler
        void handle(Integer consumerAggregateId, PingEvent event) {}
    }

    // ---- inheritance -----------------------------------------------------------------------

    /** Declares a handler but no consumer: the consumer comes from the concrete bean class. */
    static abstract class BaseHandlers {
        @EventHandler
        String inherited(Integer consumerAggregateId, InheritedEvent event) { "base" }
    }

    @Service
    @EventConsumer(SagaTestConsumer)
    static class InheritingHandlers extends BaseHandlers {}

    @Service
    @EventConsumer(SagaTestConsumer)
    static class OverridingHandlers extends BaseHandlers {
        @Override
        @EventHandler
        String inherited(Integer consumerAggregateId, InheritedEvent event) { "override" }
    }

    // ---- proxies ---------------------------------------------------------------------------

    /** The stub transaction manager counts transactions begun, so a call through the proxy is visible. */
    @Service
    @EventConsumer(SagaTestConsumer)
    static class TransactionalHandlers {
        @EventHandler
        @Transactional
        void handle(Integer consumerAggregateId, TransactionalEvent event) {}
    }

    interface TransactionalContract {
        void handle(Integer consumerAggregateId, TransactionalEvent event)
    }

    @Service
    @EventConsumer(SagaTestConsumer)
    static class InterfaceBackedTransactionalHandlers implements TransactionalContract {
        @Override
        @EventHandler
        @Transactional
        void handle(Integer consumerAggregateId, TransactionalEvent event) {}
    }

    interface UnrelatedContract {
        void somethingElse()
    }

    /** JDK-proxied (it implements an interface), but the handler is not on that interface. */
    @Service
    @EventConsumer(SagaTestConsumer)
    static class ClassOnlyTransactionalHandlers implements UnrelatedContract {
        void somethingElse() {}

        @EventHandler
        @Transactional
        void handle(Integer consumerAggregateId, TransactionalEvent event) {}
    }

    static class StubTransactionManager implements PlatformTransactionManager {
        int begun = 0

        TransactionStatus getTransaction(TransactionDefinition definition) { begun++; new SimpleTransactionStatus(true) }

        void commit(TransactionStatus status) {}

        void rollback(TransactionStatus status) {}
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class CglibTransactions {
        @Bean
        StubTransactionManager transactionManager() { new StubTransactionManager() }
    }

    @Configuration
    @EnableTransactionManagement
    static class JdkTransactions {
        @Bean
        StubTransactionManager transactionManager() { new StubTransactionManager() }
    }
}
