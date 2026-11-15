package pt.ulisboa.tecnico.socialsoftware.ms.notification

import pt.ulisboa.tecnico.socialsoftware.ms.SpockTest
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorErrorMessage
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException

import static pt.ulisboa.tecnico.socialsoftware.ms.notification.EventHandlingFixtures.*

class EventHandlerRegistryTest extends SpockTest {

    def "indexes an @EventHandler method on a @Service bean by its (consumer, event) key"() {
        when:
        def registry = registryFor(PingHandlers)

        then: 'both annotated methods are indexed; the unannotated one with the same shape is not'
        registry.registeredKeys == [key(SagaTestConsumer, PingEvent), key(SagaTestConsumer, PongEvent)] as Set
        registry.getHandler(key(SagaTestConsumer, PingEvent)).method().name == "onPing"
        registry.getHandler(key(SagaTestConsumer, PingEvent)).bean() instanceof PingHandlers
    }

    def "a (consumer, event) pair with no handler resolves to null"() {
        given:
        def registry = registryFor(PingHandlers)

        expect: 'unknown event, and known event on a consumer that does not handle it'
        registry.getHandler(key(SagaTestConsumer, InheritedEvent)) == null
        registry.getHandler(key(OtherConsumer, PingEvent)) == null
    }

    def "the same event may be handled by unrelated consumers"() {
        when:
        def registry = registryFor(PingHandlers, OtherConsumerPingHandlers)

        then:
        registry.getHandler(key(SagaTestConsumer, PingEvent)).bean() instanceof PingHandlers
        registry.getHandler(key(OtherConsumer, PingEvent)).bean() instanceof OtherConsumerPingHandlers
    }

    def "a handler behind a CGLIB transaction proxy is found and invoked through the proxy"() {
        given:
        def ctx = context(CglibTransactions, TransactionalHandlers)
        def registry = new EventHandlerRegistry(ctx)
        registry.afterSingletonsInstantiated()

        when:
        def handler = registry.getHandler(key(SagaTestConsumer, TransactionalEvent))
        handler.method().invoke(handler.bean(), 1, new TransactionalEvent())

        then: 'the indexed bean is the proxy, not the raw target'
        handler.bean().getClass().name.contains('$$SpringCGLIB$$')

        and: 'invoking the indexed method on it went through the proxy, so the transaction was opened'
        ctx.getBean(StubTransactionManager).begun == 1
    }

    def "a handler inherited from a superclass is registered once and invokes the base method"() {
        when:
        def registry = registryFor(InheritingHandlers)
        def handler = registry.getHandler(key(SagaTestConsumer, InheritedEvent))

        then:
        registry.registeredKeys == [key(SagaTestConsumer, InheritedEvent)] as Set
        handler.method().invoke(handler.bean(), 1, new InheritedEvent()) == "base"
    }

    def "an overridden handler is registered once and invokes the override"() {
        when: 'the parent and the child both carry @EventHandler on the same method'
        def registry = registryFor(OverridingHandlers)
        def handler = registry.getHandler(key(SagaTestConsumer, InheritedEvent))

        then: 'no false duplicate: only the most specific declaration is registered'
        registry.registeredKeys == [key(SagaTestConsumer, InheritedEvent)] as Set
        handler.method().invoke(handler.bean(), 1, new InheritedEvent()) == "override"
    }

    def "a handler behind a JDK proxy is invoked through the proxy when it is on the interface"() {
        given:
        def ctx = context(JdkTransactions, InterfaceBackedTransactionalHandlers)
        def registry = new EventHandlerRegistry(ctx)
        registry.afterSingletonsInstantiated()

        when:
        def handler = registry.getHandler(key(SagaTestConsumer, TransactionalEvent))
        handler.method().invoke(handler.bean(), 1, new TransactionalEvent())

        then: 'the indexed bean is a JDK proxy, and the call went through it'
        java.lang.reflect.Proxy.isProxyClass(handler.bean().getClass())
        ctx.getBean(StubTransactionManager).begun == 1
    }

    def "a handler behind a JDK proxy that is not on any proxied interface fails at startup"() {
        given:
        def registry = new EventHandlerRegistry(context(JdkTransactions, ClassOnlyTransactionalHandlers))

        when:
        registry.afterSingletonsInstantiated()

        then: 'it fails at boot, not with IllegalArgumentException on the first poll'
        def e = thrown(SimulatorException)
        e.errorMessage == SimulatorErrorMessage.EVENT_HANDLER_NOT_INVOCABLE
        e.message.contains("ClassOnlyTransactionalHandlers.handle")
    }

    def "a handler that is not (Integer, concrete Event) fails at startup: #shape"() {
        when:
        registryFor(service)

        then:
        def e = thrown(SimulatorException)
        e.errorMessage == SimulatorErrorMessage.INVALID_EVENT_HANDLER_SIGNATURE
        e.message.contains(service.simpleName + ".handle")

        where:
        shape                    | service
        "no argument"            | NoArgumentHandlers
        "only the id"            | OnlyIdHandlers
        "three arguments"        | ThreeArgumentHandlers
        "primitive int id"       | PrimitiveIdHandlers
        "arguments reversed"     | ReversedArgumentHandlers
        "base Event type"        | BaseEventHandlers
        "abstract Event subtype" | AbstractEventHandlers
    }

    def "a class with @EventHandler methods but no @EventConsumer fails at startup"() {
        when:
        registryFor(MissingConsumerHandlers)

        then:
        def e = thrown(SimulatorException)
        e.errorMessage == SimulatorErrorMessage.MISSING_EVENT_CONSUMER_FOR_EVENT_HANDLER
        e.message.contains("MissingConsumerHandlers")
    }

    def "an @EventConsumer that is not a mapped aggregate subtype fails at startup: #shape"() {
        when:
        registryFor(service)

        then:
        def e = thrown(SimulatorException)
        e.errorMessage == SimulatorErrorMessage.INVALID_EVENT_CONSUMER
        e.message.contains(consumer)

        where:
        shape              | service                   | consumer
        "Aggregate itself" | AggregateConsumerHandlers | "Aggregate"
        "not an @Entity"   | UnmappedConsumerHandlers  | "UnmappedConsumer"
    }

    def "two handlers for the same (consumer, event) fail at startup"() {
        when:
        registryFor(PingHandlers, DuplicatePingHandlers)

        then:
        def e = thrown(SimulatorException)
        e.errorMessage == SimulatorErrorMessage.DUPLICATE_EVENT_HANDLER
        e.message.contains("SagaTestConsumer/PingEvent")
    }

    def "an @EventHandler on a bean that is not a @Service is ignored"() {
        expect:
        registryFor(NotAServiceComponent).registeredKeys.isEmpty()
    }

    def "the registered keys cannot be modified from outside"() {
        when:
        registryFor(PingHandlers).registeredKeys.add(key(OtherConsumer, PingEvent))

        then:
        thrown(UnsupportedOperationException)
    }
}
