package pt.ulisboa.tecnico.socialsoftware.ms.workflow

import com.fasterxml.jackson.databind.ObjectMapper
import io.github.resilience4j.retry.Retry
import io.github.resilience4j.retry.RetryRegistry
import io.github.resilience4j.springboot3.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration
import io.github.resilience4j.springboot3.retry.autoconfigure.RetryAutoConfiguration
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.boot.autoconfigure.ImportAutoConfiguration
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.ApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Service
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.TestPropertySource
import pt.ulisboa.tecnico.socialsoftware.ms.SpockTest
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.Command
import org.springframework.beans.factory.ObjectProvider
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandDispatcher
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandHandlerDecorator
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandHandlerRegistry
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandProcessor
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.MessagingObjectMapperProvider
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.local.LocalCommandGateway
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.local.LocalCommandService

import java.util.concurrent.atomic.AtomicInteger

@SpringBootTest(classes = [TestApplication, LocalBeanConfiguration])
@ActiveProfiles("test")
@TestPropertySource(properties = [
        "resilience4j.retry.instances.commandGateway.max-attempts=5",
        "resilience4j.retry.instances.commandGateway.wait-duration=100ms",
        "resilience4j.retry.instances.commandGateway.enable-exponential-backoff=true",
        "resilience4j.retry.instances.commandGateway.exponential-backoff-multiplier=2",
        "resilience4j.retry.instances.commandGateway.retry-exceptions[0]=java.lang.RuntimeException",
        "resilience4j.retry.instances.commandGateway.ignore-exceptions[0]=pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException"
])
class CircuitBreakerTest extends SpockTest {

    @Autowired
    LocalCommandGateway localCommandGateway

    @Autowired
    RetryRegistry retryRegistry

    Retry retry

    def setup() {
        LocalBeanConfiguration.resetCounters()
        retry = retryRegistry.retry("commandGateway")
        println "Configured maxAttempts = " + retry.retryConfig.maxAttempts
    }

    def "retry mechanism retries on RuntimeException"() {
        given:
        def command = new RetryableCommand()

        when:
        def failureCount = 0
        try {
            localCommandGateway.send(command)
        } catch (RuntimeException ignored) {
            failureCount++
        }

        then:
        failureCount == 1
        LocalBeanConfiguration.retryableAttempts.get() == 5
    }

    def "retry mechanism retries on RuntimeException with sendAsync"() {
        given:
        def command = new RetryableCommand()

        when:
        def failureCount = 0
        try {
            localCommandGateway.sendAsync(command).get()
        } catch (Exception e) {
            failureCount++
            assert e.cause instanceof RuntimeException
        }

        then:
        failureCount == 1
        LocalBeanConfiguration.retryableAttempts.get() == 5
    }

    def "retry mechanism does not retry on SimulatorException"() {
        given:
        def command = new SimulatorExceptionCommand()

        when:
        def failureCount = 0
        try {
            localCommandGateway.send(command)
        } catch (SimulatorException ignored) {
            failureCount++
        }

        then:
        failureCount == 1
        LocalBeanConfiguration.simulatorExceptionAttempts.get() == 1
    }

    def "retry mechanism does not retry on SimulatorException with sendAsync"() {
        given:
        def command = new SimulatorExceptionCommand()

        when:
        def failureCount = 0
        try {
            localCommandGateway.sendAsync(command).get()
        } catch (Exception e) {
            failureCount++
            assert e.cause instanceof SimulatorException
        }

        then:
        failureCount == 1
        LocalBeanConfiguration.simulatorExceptionAttempts.get() == 1
    }

    def "retry mechanism succeeds after retries"() {
        given:
        def command = new EventuallySucceedsCommand()

        when:
        def result = localCommandGateway.send(command)

        then:
        result == "Success after retries"
        LocalBeanConfiguration.eventuallySucceedsAttempts.get() == 3
    }

    def "retry mechanism succeeds after retries with sendAsync"() {
        given:
        def command = new EventuallySucceedsCommand()

        when:
        def result = localCommandGateway.sendAsync(command).get()

        then:
        result == "Success after retries"
        LocalBeanConfiguration.eventuallySucceedsAttempts.get() == 3
    }

    def "retry metrics are recorded correctly"() {
        given:
        def command = new RetryableCommand()

        when:
        try {
            localCommandGateway.send(command)
        } catch (RuntimeException ignored) {}

        then:
        LocalBeanConfiguration.retryableAttempts.get() == 5
    }

    def "exponential backoff increases wait time between retries"() {
        given:
        def command = new TimedCommand()

        when:
        try {
            localCommandGateway.send(command)
        } catch (RuntimeException ignored) {}

        then: "intervals should increase exponentially"
        LocalBeanConfiguration.timedAttempts.get() == 5
        def timestamps = LocalBeanConfiguration.timedTimestamps
        timestamps.size() == 5

        and: "each interval should be roughly double the previous"
        def intervals = []
        for (int i = 1; i < timestamps.size(); i++) {
            intervals << (timestamps[i] - timestamps[i - 1])
        }
        for (int i = 1; i < intervals.size(); i++) {
            assert intervals[i] > intervals[i - 1] * 0.8:
                    "Interval ${i} (${intervals[i]}ms) should be larger than interval ${i-1} (${intervals[i-1]}ms)"
        }
        println "Retry intervals: ${intervals}ms"
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = [DataSourceAutoConfiguration, HibernateJpaAutoConfiguration])
    @ImportAutoConfiguration([RetryAutoConfiguration, CircuitBreakerAutoConfiguration])
    static class TestApplication {}

    @Configuration
    static class LocalBeanConfiguration {
        static final AtomicInteger retryableAttempts = new AtomicInteger()
        static final AtomicInteger simulatorExceptionAttempts = new AtomicInteger()
        static final AtomicInteger eventuallySucceedsAttempts = new AtomicInteger()
        static final AtomicInteger slowAttempts = new AtomicInteger()
        static final AtomicInteger timedAttempts = new AtomicInteger()
        static final List<Long> timedTimestamps = Collections.synchronizedList(new ArrayList<>())

        static void resetCounters() {
            retryableAttempts.set(0)
            simulatorExceptionAttempts.set(0)
            eventuallySucceedsAttempts.set(0)
            slowAttempts.set(0)
            timedAttempts.set(0)
            timedTimestamps.clear()
        }

        @Bean
        MessagingObjectMapperProvider messagingObjectMapperProvider() {
            return new MessagingObjectMapperProvider(new ObjectMapper().findAndRegisterModules())
        }

        @Bean
        LocalCommandService localCommandService(CommandProcessor commandProcessor, MessagingObjectMapperProvider mapperProvider) {
            return new LocalCommandService(commandProcessor, mapperProvider)
        }

        @Bean
        LocalCommandGateway localCommandGateway(ApplicationContext applicationContext, RetryRegistry registry, LocalCommandService localCommandService, MessagingObjectMapperProvider mapperProvider) {
            return new LocalCommandGateway(applicationContext, registry, localCommandService, mapperProvider)
        }

        @Bean
        CommandHandlerRegistry commandHandlerRegistry(ApplicationContext applicationContext) {
            return new CommandHandlerRegistry(applicationContext)
        }

        @Bean
        CommandDispatcher commandDispatcher(CommandHandlerRegistry registry) {
            return new CommandDispatcher(registry)
        }

        @Bean
        CommandProcessor commandProcessor(CommandDispatcher dispatcher,
                                          ObjectProvider<CommandHandlerDecorator> decoratorProvider) {
            return new CommandProcessor(dispatcher, decoratorProvider)
        }

        @Bean
        RetryTestService retryTestService() {
            return new RetryTestService()
        }
    }

    static class RetryableCommand extends Command {
        RetryableCommand() { super(null, "test", null) }
    }

    static class SimulatorExceptionCommand extends Command {
        SimulatorExceptionCommand() { super(null, "test", null) }
    }

    static class EventuallySucceedsCommand extends Command {
        EventuallySucceedsCommand() { super(null, "test", null) }
    }

    static class SlowCommand extends Command {
        SlowCommand() { super(null, "test", null) }
    }

    static class TimedCommand extends Command {
        TimedCommand() { super(null, "test", null) }
    }

    @Service
    static class RetryTestService {

        @CommandHandler
        static Object retryable(RetryableCommand command) {
            LocalBeanConfiguration.retryableAttempts.incrementAndGet()
            throw new RuntimeException("Simulated retriable failure")
        }

        @CommandHandler
        static Object simulatorException(SimulatorExceptionCommand command) {
            LocalBeanConfiguration.simulatorExceptionAttempts.incrementAndGet()
            throw new SimulatorException("Should not retry")
        }

        @CommandHandler
        static Object eventuallySucceeds(EventuallySucceedsCommand command) {
            def attempts = LocalBeanConfiguration.eventuallySucceedsAttempts.incrementAndGet()
            if (attempts < 3) {
                throw new RuntimeException("Temporary failure")
            }
            return "Success after retries"
        }

        @CommandHandler
        static Object slow(SlowCommand command) {
            LocalBeanConfiguration.slowAttempts.incrementAndGet()
            try {
                Thread.sleep(3000)
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt()
            }
            return "Should not reach here"
        }

        @CommandHandler
        static Object timed(TimedCommand command) {
            LocalBeanConfiguration.timedAttempts.incrementAndGet()
            LocalBeanConfiguration.timedTimestamps.add(System.currentTimeMillis())
            throw new RuntimeException("Timed failure")
        }
    }
}
