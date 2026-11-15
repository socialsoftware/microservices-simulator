package pt.ulisboa.tecnico.socialsoftware.ms.messaging;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a method on a {@code @Service} bean as the handler of one command type. The method must
 * declare exactly one parameter, a {@link Command} subtype, which is the command type it handles.
 *
 * <p>Each command type has exactly one handler. The command carries everything the method needs,
 * including the unit of work it runs in ({@code command.getUnitOfWork()}).
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface CommandHandler {}
