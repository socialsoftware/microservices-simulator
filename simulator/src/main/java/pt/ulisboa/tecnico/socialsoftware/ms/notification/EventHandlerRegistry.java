package pt.ulisboa.tecnico.socialsoftware.ms.notification;

import jakarta.persistence.Entity;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Aggregate;
import pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Event;
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorErrorMessage;
import pt.ulisboa.tecnico.socialsoftware.ms.exception.SimulatorException;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Component
public class EventHandlerRegistry implements SmartInitializingSingleton {

    private final ApplicationContext context;
    private final Map<EventHandlerKey, EventHandlerMethod> handlers = new HashMap<>();

    public EventHandlerRegistry(ApplicationContext context) {
        this.context = context;
    }

    @Override
    public void afterSingletonsInstantiated() {
        // Runs once, after every singleton (and its AOP/@Transactional proxy) is fully built,
        // so the beans indexed here are the proxies, not raw targets.
        Map<String, Object> beans = context.getBeansWithAnnotation(Service.class);
        for (Object bean : beans.values()) {
            Class<?> targetClass = ClassUtils.getUserClass(AopUtils.getTargetClass(bean));

            Map<Method, EventHandler> annotated = MethodIntrospector.selectMethods(targetClass,
                    (MethodIntrospector.MetadataLookup<EventHandler>) method ->
                            AnnotatedElementUtils.findMergedAnnotation(method, EventHandler.class));

            if (annotated.isEmpty()) {
                continue;
            }

            // The consumer is declared once, on the class, and shared by all of its handlers.
            EventConsumer consumer = AnnotatedElementUtils.findMergedAnnotation(targetClass, EventConsumer.class);
            if (consumer == null) {
                throw new SimulatorException(SimulatorErrorMessage.MISSING_EVENT_CONSUMER_FOR_EVENT_HANDLER, targetClass.getSimpleName());
            }

            // @Entity is not @Inherited, so this asks whether the consumer type itself is mapped:
            // only a mapped type has rows to poll.
            Class<? extends Aggregate> consumerType = consumer.value();
            if (consumerType == Aggregate.class || !consumerType.isAnnotationPresent(Entity.class)) {
                throw new SimulatorException(SimulatorErrorMessage.INVALID_EVENT_CONSUMER, consumerType.getName());
            }

            for (Method method : annotated.keySet()) {
                String methodLocation = targetClass.getSimpleName() + "." + method.getName();

                // Two-argument shape: (Integer consumerAggregateId, Event event). An abstract
                // event type is rejected because events are polled by exact type, so it would never run.
                Class<?>[] parameters = method.getParameterTypes();
                if (parameters.length != 2
                        || parameters[0] != Integer.class
                        || !Event.class.isAssignableFrom(parameters[1])
                        || Modifier.isAbstract(parameters[1].getModifiers())) {
                    throw new SimulatorException(SimulatorErrorMessage.INVALID_EVENT_HANDLER_SIGNATURE, methodLocation);
                }

                EventHandlerKey key = new EventHandlerKey(consumerType, parameters[1].asSubclass(Event.class));
                Method invocable;
                try {
                    invocable = AopUtils.selectInvocableMethod(method, bean.getClass());
                }
                catch (IllegalStateException e) {
                    throw new SimulatorException(SimulatorErrorMessage.EVENT_HANDLER_NOT_INVOCABLE, methodLocation);
                }
                ReflectionUtils.makeAccessible(invocable);

                EventHandlerMethod existing = handlers.putIfAbsent(key, new EventHandlerMethod(bean, invocable));
                if (existing != null) {
                    throw new SimulatorException(SimulatorErrorMessage.DUPLICATE_EVENT_HANDLER, key.toString());
                }
            }
        }
    }

    public EventHandlerMethod getHandler(EventHandlerKey key) {
        return handlers.get(key);
    }

    public Set<EventHandlerKey> getRegisteredKeys() {
        return Collections.unmodifiableSet(handlers.keySet());
    }
}
