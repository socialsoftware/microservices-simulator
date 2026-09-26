package pt.ulisboa.tecnico.socialsoftware.ms.messaging

import pt.ulisboa.tecnico.socialsoftware.ms.SpockTest
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorErrorMessage
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException

import static pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandHandlingFixtures.*

class CommandDispatcherTest extends SpockTest {

    def dispatcher = new CommandDispatcher(registryFor(PingService))

    def "a command reaches its handler and the handler's return value comes back"() {
        expect:
        dispatcher.dispatch(new PingCommand(7)) == "pong:7"
    }

    def "a bare Command dispatches to null instead of failing"() {
        // Saga compensations send a bare Command only so the
        // decorator can release the semantic lock;
        expect:
        dispatcher.dispatch(new Command(null, "test", 1)) == null
    }

    def "a Command subclass with no handler fails loudly"() {
        when:
        dispatcher.dispatch(new UnhandledCommand())

        then:
        def e = thrown(SimulatorException)
        e.errorMessage == SimulatorErrorMessage.NO_HANDLER_FOUND_FOR_COMMAND
        e.message.contains("UnhandledCommand")
    }

    def "a handler's own exception propagates unwrapped"() {
        when:
        dispatcher.dispatch(new FailCommand())

        then: 'not the reflective InvocationTargetException wrapper'
        def e = thrown(IllegalStateException)
        e.message == "handler failed"
    }
}
