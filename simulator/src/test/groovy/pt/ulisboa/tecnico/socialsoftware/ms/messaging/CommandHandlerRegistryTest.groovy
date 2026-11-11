package pt.ulisboa.tecnico.socialsoftware.ms.messaging

import pt.ulisboa.tecnico.socialsoftware.ms.SpockTest
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorErrorMessage
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException

import static pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandHandlingFixtures.*

class CommandHandlerRegistryTest extends SpockTest {

    def "indexes a @CommandHandler method on a @Service bean by its command type"() {
        when:
        def registry = registryFor(PingService)

        then: 'both annotated methods are indexed; the unannotated one taking the same type is not'
        registry.registeredCommandTypes == [PingCommand, FailCommand] as Set
        registry.getHandler(PingCommand).method().name == "ping"
        registry.getHandler(PingCommand).bean() instanceof PingService
    }

    def "a command type with no handler resolves to null"() {
        expect:
        registryFor(PingService).getHandler(UnhandledCommand) == null
    }

    def "a handler behind a CGLIB transaction proxy is found and invoked through the proxy"() {
        given:
        def ctx = context(CglibTransactions, TransactionalService)
        def registry = new CommandHandlerRegistry(ctx)
        registry.afterSingletonsInstantiated()

        when:
        new CommandDispatcher(registry).dispatch(new TransactionalCommand())

        then: 'the indexed bean is the proxy, not the raw target'
        registry.getHandler(TransactionalCommand).bean().getClass().name.contains('$$SpringCGLIB$$')

        and: 'dispatch went through the proxy, so the transaction was opened'
        ctx.getBean(StubTransactionManager).begun == 1
    }

    def "a handler inherited from a superclass is registered once and dispatches"() {
        when:
        def registry = registryFor(InheritingService)

        then:
        registry.registeredCommandTypes == [InheritedCommand] as Set
        new CommandDispatcher(registry).dispatch(new InheritedCommand()) == "base"
    }

    def "an overridden handler is registered once and dispatches to the override"() {
        when: 'the parent and the child both carry @CommandHandler on the same method'
        def registry = registryFor(OverridingService)

        then: 'no false duplicate: only the most specific declaration is registered'
        registry.registeredCommandTypes == [InheritedCommand] as Set
        new CommandDispatcher(registry).dispatch(new InheritedCommand()) == "override"
    }

    def "a handler behind a JDK proxy is dispatched through the proxy when it is on the interface"() {
        given:
        def ctx = context(JdkTransactions, InterfaceBackedTransactionalService)
        def registry = new CommandHandlerRegistry(ctx)
        registry.afterSingletonsInstantiated()

        when:
        new CommandDispatcher(registry).dispatch(new TransactionalCommand())

        then: 'the indexed bean is a JDK proxy, and dispatch went through it'
        java.lang.reflect.Proxy.isProxyClass(registry.getHandler(TransactionalCommand).bean().getClass())
        ctx.getBean(StubTransactionManager).begun == 1
    }

    def "a handler behind a JDK proxy that is not on any proxied interface fails at startup"() {
        given:
        def registry = new CommandHandlerRegistry(context(JdkTransactions, ClassOnlyTransactionalService))

        when:
        registry.afterSingletonsInstantiated()

        then: 'it fails at boot, not with IllegalArgumentException on the first command'
        def e = thrown(SimulatorException)
        e.errorMessage == SimulatorErrorMessage.COMMAND_HANDLER_NOT_INVOCABLE
        e.message.contains("ClassOnlyTransactionalService.handle")
    }

    def "a handler that does not take exactly one Command fails at startup: #shape"() {
        when:
        registryFor(service)

        then:
        def e = thrown(SimulatorException)
        e.errorMessage == SimulatorErrorMessage.MISSING_COMMAND_FOR_COMMAND_HANDLER
        e.message.contains(service.simpleName)

        where:
        shape                  | service
        "no argument"          | NoArgumentHandlerService
        "two arguments"        | TwoArgumentHandlerService
        "non-Command argument" | NonCommandHandlerService
    }

    def "two handlers for the same command type fail at startup"() {
        when:
        registryFor(PingService, DuplicatePingService)

        then:
        def e = thrown(SimulatorException)
        e.errorMessage == SimulatorErrorMessage.DUPLICATE_COMMAND_HANDLER
        e.message.contains("PingCommand")
    }

    def "the registered command types cannot be modified from outside"() {
        when:
        registryFor(PingService).registeredCommandTypes.add(UnhandledCommand)

        then:
        thrown(UnsupportedOperationException)
    }
}
