package pt.ulisboa.tecnico.socialsoftware.ms.messaging.stream

import org.springframework.beans.factory.support.DefaultListableBeanFactory
import org.springframework.beans.factory.support.RootBeanDefinition
import org.springframework.mock.env.MockEnvironment
import pt.ulisboa.tecnico.socialsoftware.ms.SpockTest

class StreamCommandChannelRegistrarTest extends SpockTest {

    def registry = new DefaultListableBeanFactory()
    def environment = new MockEnvironment()
    def registrar = new StreamCommandChannelRegistrar()

    def setup() {
        registrar.setEnvironment(environment)
    }

    def "centralized stream: one inbound channel per service listed in the function definition"() {
        given: 'a single process hosting every service, as in the quizzes application.yaml'
        environment.setProperty("spring.application.name", "quizzes")
        environment.setProperty("spring.cloud.function.definition",
                "courseEventSubscriber; userEventSubscriber; commandResponseChannel; " +
                        "courseServiceCommandChannel; userServiceCommandChannel; topicServiceCommandChannel;")

        when:
        registrar.postProcessBeanDefinitionRegistry(registry)

        then:
        commandChannels() == ["courseServiceCommandChannel", "topicServiceCommandChannel", "userServiceCommandChannel"] as Set
    }

    def "distributed stream: a service process gets only its own inbound channel"() {
        given: 'the course deployable, as in application-course-service.yaml'
        environment.setProperty("spring.application.name", "course")
        environment.setProperty("spring.cloud.function.definition",
                "commandResponseChannel;courseServiceCommandChannel;courseEventSubscriber;")

        when:
        registrar.postProcessBeanDefinitionRegistry(registry)

        then:
        commandChannels() == ["courseServiceCommandChannel"] as Set
    }

    def "a channel bean already defined by the application is left untouched"() {
        given:
        environment.setProperty("spring.cloud.function.definition", "courseServiceCommandChannel")
        def existing = new RootBeanDefinition(Object)
        registry.registerBeanDefinition("courseServiceCommandChannel", existing)

        when:
        registrar.postProcessBeanDefinitionRegistry(registry)

        then:
        registry.getBeanDefinition("courseServiceCommandChannel").is(existing)
    }

    def "no function definition registers no channel"() {
        given:
        environment.setProperty("spring.application.name", "course")

        when:
        registrar.postProcessBeanDefinitionRegistry(registry)

        then:
        commandChannels().isEmpty()
    }

    private Set<String> commandChannels() {
        registry.beanDefinitionNames.findAll { it.endsWith("ServiceCommandChannel") } as Set
    }
}
