package pt.ulisboa.tecnico.socialsoftware.ms.messaging;

import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.util.ReflectionUtils;
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorErrorMessage;
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException;
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.api.CommandHandler;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Component
public class CommandHandlerRegistry implements SmartInitializingSingleton {

    private final ApplicationContext context;
    private final Map<Class<?>, HandlerMethod> handlers = new HashMap<>();

    public CommandHandlerRegistry(ApplicationContext context) {
        this.context = context;
    }

    @Override
    public void afterSingletonsInstantiated() {
        // Runs once, after every singleton (and its AOP/@Transactional proxy) is fully built,
        // so the beans indexed here are the proxies, not raw targets.
        Map<String, Object> beans = context.getBeansWithAnnotation(Service.class);
        for (Object bean : beans.values()) {
            Class<?> targetClass = AopUtils.getTargetClass(bean);
            ReflectionUtils.doWithMethods(targetClass, method -> {
                if (!AnnotatedElementUtils.hasAnnotation(method, CommandHandler.class)) {
                    return;
                }

                // Single-argument shape: the command carries everything the method needs,
                // including the unit of work (command.getUnitOfWork()).
                if (method.getParameterCount() != 1
                        || !Command.class.isAssignableFrom(method.getParameterTypes()[0])) {
                    throw new SimulatorException(SimulatorErrorMessage.MISSING_COMMAND_FOR_COMMAND_HANDLER,
                            targetClass.getSimpleName() + "." + method.getName());
                }

                Class<?> commandType = method.getParameterTypes()[0];
                ReflectionUtils.makeAccessible(method);

                HandlerMethod existing = handlers.putIfAbsent(commandType, new HandlerMethod(bean, method));
                if (existing != null) {
                    throw new SimulatorException(SimulatorErrorMessage.DUPLICATE_COMMAND_HANDLER, commandType.getSimpleName());
                }
            }, ReflectionUtils.USER_DECLARED_METHODS);
        }
    }

    public HandlerMethod getHandler(Class<?> commandType) {
        return handlers.get(commandType);
    }

    public Set<Class<?>> getRegisteredCommandTypes() {
        return Collections.unmodifiableSet(handlers.keySet());
    }
}