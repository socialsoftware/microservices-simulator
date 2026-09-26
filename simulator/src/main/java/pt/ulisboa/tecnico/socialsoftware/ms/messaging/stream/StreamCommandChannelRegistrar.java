package pt.ulisboa.tecnico.socialsoftware.ms.messaging.stream;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.Profile;
import org.springframework.core.ResolvableType;
import org.springframework.core.env.Environment;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Component;

import java.util.function.Consumer;
import java.util.logging.Logger;

@Component
@Profile("stream")
public class StreamCommandChannelRegistrar implements BeanDefinitionRegistryPostProcessor, EnvironmentAware {

    private static final Logger logger = Logger.getLogger(StreamCommandChannelRegistrar.class.getName());

    private static final String CHANNEL_SUFFIX = "ServiceCommandChannel";

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) throws BeansException {
        // @CommandHandler methods are only discoverable once singletons exist, far later than this
        // post-processor runs, so the services this process hosts cannot be read from the handlers.
        // The function definition already lists them: every `<service>ServiceCommandChannel` entry
        // is an inbound channel the configuration expects to bind. A distributed deployment lists
        // its one service; the centralized one lists every service it hosts.
        String definition = environment.getProperty("spring.cloud.function.definition");
        if (definition == null || definition.isBlank()) {
            logger.warning("spring.cloud.function.definition is not set; no stream command channel registered");
            return;
        }

        for (String functionName : definition.split(";")) {
            String channelBeanName = functionName.trim();
            if (!channelBeanName.endsWith(CHANNEL_SUFFIX) || registry.containsBeanDefinition(channelBeanName)) {
                continue;
            }

            logger.info("Auto-registering stream command channel: " + channelBeanName);

            RootBeanDefinition channelDef = new RootBeanDefinition();
            channelDef.setTargetType(ResolvableType.forClassWithGenerics(Consumer.class, Message.class));
            channelDef.setInstanceSupplier(() -> {
                StreamCommandService service = ((ConfigurableListableBeanFactory) registry)
                        .getBean(StreamCommandService.class);
                return (Consumer<Message<?>>) service::send;
            });
            registry.registerBeanDefinition(channelBeanName, channelDef);
        }
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        // No-op
    }
}
