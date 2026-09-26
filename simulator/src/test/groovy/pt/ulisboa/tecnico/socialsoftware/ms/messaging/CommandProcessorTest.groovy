package pt.ulisboa.tecnico.socialsoftware.ms.messaging

import org.springframework.beans.factory.ObjectProvider
import pt.ulisboa.tecnico.socialsoftware.ms.SpockTest

import static pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandHandlingFixtures.*

class CommandProcessorTest extends SpockTest {

    def dispatcher = new CommandDispatcher(registryFor(PingService))

    def "without a decorator, a command goes straight to the dispatcher"() {
        given:
        def noDecorator = context(PingService).getBeanProvider(CommandHandlerDecorator)
        def processor = new CommandProcessor(dispatcher, noDecorator)

        expect:
        processor.process(new PingCommand(3)) == "pong:3"
    }

    def "with a decorator, the decorator wraps dispatch"() {
        given:
        def decorator = new CyclicDecorator(null)
        ObjectProvider<CommandHandlerDecorator> provider = Stub { getIfAvailable() >> decorator }
        def processor = new CommandProcessor(dispatcher, provider)
        def command = new PingCommand(5)

        expect:
        processor.process(command) == "decorated:pong:5"
        decorator.seen == [command]
    }

    def "the decorator is resolved when a command is processed, not when the processor is built"() {
        given:
        ObjectProvider<CommandHandlerDecorator> provider = Mock()

        when:
        def processor = new CommandProcessor(dispatcher, provider)

        then: 'building the processor never touches the decorator'
        0 * provider._

        when:
        processor.process(new PingCommand(1))

        then:
        1 * provider.getIfAvailable() >> null
    }

    def "a decorator that depends on the processor does not create a bean cycle"() {
        given:
        def ctx = context(CommandHandlerRegistry, CommandDispatcher, CommandProcessor, CyclicDecorator, PingService)

        when:
        def result = ctx.getBean(CommandProcessor).process(new PingCommand(9))

        then:
        result == "decorated:pong:9"
        ctx.getBean(CyclicDecorator).processor.is(ctx.getBean(CommandProcessor))
    }
}
