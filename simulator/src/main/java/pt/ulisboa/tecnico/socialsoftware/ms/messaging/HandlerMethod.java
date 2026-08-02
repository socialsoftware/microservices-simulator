package pt.ulisboa.tecnico.socialsoftware.ms.messaging;

import java.lang.reflect.Method;

public record HandlerMethod(Object bean, Method method) {}