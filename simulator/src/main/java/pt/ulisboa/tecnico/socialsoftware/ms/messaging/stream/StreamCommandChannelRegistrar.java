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

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) throws BeansException {
        // Command handling is now discovered reflectively from @CommandHandler methods, which are
        // only visible once singletons exist — far later than this post-processor runs. A stream
        // deployment hosts exactly one service per application anyway, so the inbound channel is
        // derived from the application name (matching the `<name>ServiceCommandChannel` bean that
        // the per-service YAML lists under spring.cloud.function.definition).
        // NOTE: stream is not exercised by the test suites; revisit before relying on it.
        String appName = environment.getProperty("spring.application.name");
        if (appName == null || appName.isEmpty()) {
            logger.warning("spring.application.name is not set; no stream command channel registered");
            return;
        }

        String channelBeanName = appName + "ServiceCommandChannel";
        if (registry.containsBeanDefinition(channelBeanName)) {
            return;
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

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        // No-op
    }
}
