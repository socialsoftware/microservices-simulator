package pt.ulisboa.tecnico.socialsoftware.ms.exception;

public final class SimulatorErrorMessage {
    private SimulatorErrorMessage() {
    }

    public static final String UNDEFINED_TRANSACTIONAL_MODEL = "Undefined transactional model.";

    public static final String AGGREGATE_BEING_USED_IN_OTHER_SAGA = "Aggregate is being used in %s saga.";

    public static final String INVALID_AGGREGATE_TYPE = "Aggregate type %s does not exist";

    public static final String AGGREGATE_DELETED = "Aggregate %s with aggregate id %d already deleted.";
    public static final String AGGREGATE_NOT_FOUND = "Aggregate with aggregate id %d does not exist.";

    public static final String VERSION_MANAGER_DOES_NOT_EXIST = "Version manager does not exist.";

    public static final String AGGREGATE_MERGE_FAILURE = "Two versions of aggregate %d cannot be merged.";
    public static final String AGGREGATE_MERGE_FAILURE_DUE_TO_INTENSIONS_CONFLICT = "Two versions of aggregate cannot be merged due to intensions conflict: %s";

    public static final String CANNOT_PERFORM_CAUSAL_READ = "Cannot causally read object with aggregate id %d.";
    public static final String CANNOT_PERFORM_CAUSAL_READ_DUE_TO_EMITTED_EVENT_NOT_PROCESSED = "Cannot causally read object of class %s to causal snapshot because emitted event %s was not processed";
    public static final String INVALID_PREV = "Prev does not match the type of the aggregate.";
    public static final String NO_PRIMARY_AGGREGATE_FOUND = "No primary aggregate was found within the transactional context.";
    public static final String TOO_MANY_PRIMARY_AGGREGATE_FOUND = "More than one primary aggregates were found within the transactional context";
    public static final String INVARIANT_BREAK = "Aggregate %d breaks invariants";
    public static final String INVALID_EVENT_TYPE = "Invalid event type %s.";
    public static final String CANNOT_MODIFY_INACTIVE_AGGREGATE = "Cannot update aggregate %d because it is INACTIVE.";
    public static final String CANNOT_COMMIT_CAUSAL = "Cannot commit causal transaction: %s";

    public static final String NO_HANDLER_FOUND_FOR_COMMAND = "No @CommandHandler annotation found for command: %s";
    public static final String MISSING_COMMAND_FOR_COMMAND_HANDLER = "Method annotated with @CommandHandler must declare exactly one Command parameter: %s";
    public static final String DUPLICATE_COMMAND_HANDLER = "Duplicate @CommandHandler annotation found for command: %s";
    public static final String COMMAND_HANDLER_NOT_INVOCABLE = "@CommandHandler method cannot be invoked through its bean proxy (declare it on the proxied interface, or use proxyTargetClass = true): %s";

    public static final String INVALID_EVENT_HANDLER_SIGNATURE = "Method annotated with @EventHandler must declare exactly (Integer consumerAggregateId, <concrete Event subtype> event): %s";
    public static final String MISSING_EVENT_CONSUMER_FOR_EVENT_HANDLER = "Class declaring @EventHandler methods must be annotated with @EventConsumer: %s";
    public static final String INVALID_EVENT_CONSUMER = "@EventConsumer must name an @Entity aggregate type other than Aggregate itself: %s";
    public static final String DUPLICATE_EVENT_HANDLER = "Duplicate @EventHandler annotation found for consumer/event: %s";
    public static final String NO_HANDLER_FOUND_FOR_EVENT = "No @EventHandler annotation found for consumer/event: %s";
    public static final String EVENT_CONSUMER_NOT_MANAGED ="@EventConsumer %s is not an entity of this service's persistence unit, so its subscribers cannot be read";
    public static final String EVENT_HANDLER_NOT_INVOCABLE = "@EventHandler method cannot be invoked through its bean proxy (declare it on the proxied interface, or use proxyTargetClass = true): %s";

}
