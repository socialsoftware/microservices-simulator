package pt.ulisboa.tecnico.socialsoftware.ms.messaging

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
import org.springframework.transaction.support.TransactionSynchronizationManager

import java.util.function.Function

class CommandHandlingFixtures {

    static AnnotationConfigApplicationContext context(Class<?>... components) {
        def ctx = new AnnotationConfigApplicationContext()
        ctx.register(components)
        ctx.refresh()
        return ctx
    }

    static CommandHandlerRegistry registryFor(Class<?>... components) {
        def registry = new CommandHandlerRegistry(context(components))
        registry.afterSingletonsInstantiated()
        return registry
    }

    // ---- commands --------------------------------------------------------------------------

    static class PingCommand extends Command {
        PingCommand(Integer id) { super(null, "test", id) }
    }

    static class FailCommand extends Command {
        FailCommand() { super(null, "test", 0) }
    }

    static class UnhandledCommand extends Command {
        UnhandledCommand() { super(null, "test", 0) }
    }

    static class InheritedCommand extends Command {
        InheritedCommand() { super(null, "test", 0) }
    }

    static class TransactionalCommand extends Command {
        TransactionalCommand() { super(null, "test", 0) }
    }

    // ---- well-formed handlers --------------------------------------------------------------

    @Service
    static class PingService {
        @CommandHandler
        String ping(PingCommand command) { "pong:" + command.rootAggregateId }

        @CommandHandler
        void fail(FailCommand command) { throw new IllegalStateException("handler failed") }

        String notAHandler(PingCommand command) { "ignored" }
    }

    @Component
    static class NotAServiceComponent {
        @CommandHandler
        String ping(PingCommand command) { "component" }
    }

    @Service
    static class DuplicatePingService {
        @CommandHandler
        String alsoPing(PingCommand command) { "duplicate" }
    }

    // ---- malformed handlers ----------------------------------------------------------------

    @Service
    static class NoArgumentHandlerService {
        @CommandHandler
        String handle() { "none" }
    }

    @Service
    static class TwoArgumentHandlerService {
        @CommandHandler
        String handle(PingCommand command, String extra) { "two" }
    }

    @Service
    static class NonCommandHandlerService {
        @CommandHandler
        String handle(String notACommand) { "string" }
    }

    // ---- inheritance -----------------------------------------------------------------------

    static abstract class BaseHandlerService {
        @CommandHandler
        String inherited(InheritedCommand command) { "base" }
    }

    @Service
    static class InheritingService extends BaseHandlerService {}

    @Service
    static class OverridingService extends BaseHandlerService {
        @Override
        @CommandHandler
        String inherited(InheritedCommand command) { "override" }
    }

    // ---- proxies ---------------------------------------------------------------------------

    /** Records whether the handler ran inside a transaction opened by the proxy. */
    @Service
    static class TransactionalService {
        @CommandHandler
        @Transactional
        Boolean handle(TransactionalCommand command) {
            TransactionSynchronizationManager.isActualTransactionActive()
        }
    }

    interface TransactionalContract {
        Boolean handle(TransactionalCommand command)
    }

    @Service
    static class InterfaceBackedTransactionalService implements TransactionalContract {
        @Override
        @CommandHandler
        @Transactional
        Boolean handle(TransactionalCommand command) {
            TransactionSynchronizationManager.isActualTransactionActive()
        }
    }

    interface UnrelatedContract {
        void somethingElse()
    }

    /** JDK-proxied (it implements an interface), but the handler is not on that interface. */
    @Service
    static class ClassOnlyTransactionalService implements UnrelatedContract {
        void somethingElse() {}

        @CommandHandler
        @Transactional
        Boolean handle(TransactionalCommand command) {
            TransactionSynchronizationManager.isActualTransactionActive()
        }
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

    // ---- processor wiring ------------------------------------------------------------------

    @Component
    static class CyclicDecorator implements CommandHandlerDecorator {
        final CommandProcessor processor
        final List<Command> seen = []

        CyclicDecorator(CommandProcessor processor) { this.processor = processor }

        Object handle(Command command, Function<Command, Object> callback) {
            seen << command
            "decorated:" + callback.apply(command)
        }
    }
}
