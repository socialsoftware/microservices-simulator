package pt.ulisboa.tecnico.socialsoftware.ms.notification;

import java.lang.reflect.Method;

public record EventHandlerMethod(Object bean, Method method) {}
