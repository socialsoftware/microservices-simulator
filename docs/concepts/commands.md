# Commands

Commands are the messages that cross the boundary between the Functionality layer and the Service layer. Every inter-service call inside a workflow step is expressed as a command dispatched through `CommandGateway`.

---

## What a Command Is

A `Command` subclass carries the inputs for one service operation. It holds the unit of work, the target service name, the primary aggregate ID (passed to `super(...)`), and any domain-specific payload fields.

```java
public class AddShipmentItemCommand extends Command {
    private Integer shipmentAggregateId;
    private WarehouseDto warehouseDto;

    protected AddShipmentItemCommand() {}

    public AddShipmentItemCommand(UnitOfWork unitOfWork, String serviceName,
                                  Integer shipmentAggregateId, WarehouseDto warehouseDto) {
        super(unitOfWork, serviceName, shipmentAggregateId);
        this.shipmentAggregateId = shipmentAggregateId;
        this.warehouseDto = warehouseDto;
    }

    public Integer getShipmentAggregateId() { return shipmentAggregateId; }
    public WarehouseDto getWarehouseDto() { return warehouseDto; }

    public void setShipmentAggregateId(Integer shipmentAggregateId) { this.shipmentAggregateId = shipmentAggregateId; }
    public void setWarehouseDto(WarehouseDto warehouseDto) { this.warehouseDto = warehouseDto; }
}
```

> **The no-arg constructor and the setters are mandatory, not stylistic.** The test profile sets
> `local.messaging.serialize: true` to mimic remote communication, so every command round-trips
> through Jackson before it reaches its handler. A command with only a multi-arg constructor and
> getters fails to deserialize at runtime, on the first command the application sends.

`super(unitOfWork, serviceName, aggregateId)`:
- `unitOfWork` — the active `SagaUnitOfWork` for this workflow execution.
- `serviceName` — the routing key. Always `ServiceMapping.{AGGREGATE}.getServiceName()` (e.g. `ServiceMapping.SHIPMENT.getServiceName()` → `"shipment"`), never a hardcoded literal. It decides which deployable the command is sent to, not which method handles it — see [§ Handling Commands](#handling-commands-commandhandler) below.
- `aggregateId` — stored on the base `Command` as `rootAggregateId`. It is the aggregate whose
  **semantic lock lifecycle** this command participates in. It has no consumers in the `unitOfWork`
  package; under sagas it is read only by `SagaCommandHandler`, for
  `verifySagaState(rootAggregateId, forbiddenStates)` and for lock registration.

Commands are plain data carriers — no business logic, no Spring beans.

> **When there is no root aggregate to name, pass `null`.** Several step shapes have none: a
> **create** command, whose id the service has not minted yet (it generates it via
> `aggregateIdGeneratorService`); an **unfiltered collection read** - a `Get{Aggregates}Command` that
> returns every instance of its type and so takes no id at all; and a **composite-key read** - a
> `Get{Aggregate}By{Field}Command` that names its target by a compound domain key held on the
> aggregate, so the target's own id is unknown until the service has resolved that key.
>
> A **filtered** collection read is not one of them: its filter *is* a foreign aggregate id, which it
> passes.
>
> This is safe rather than merely tolerated, and the reason is a property of the *step*, not of
> createness: the field is dereferenced only by `SagaCommandHandler`, and only for a `SagaCommand`
> carrying forbidden states or a semantic lock. A step that declares neither never reaches that code.
> All the shapes above declare neither. Version conflict detection is unaffected either way; it operates
> on the aggregates registered read/changed with the unit of work, not on this field.
>
> The converse still holds: a step that *does* declare a semantic lock or forbidden states must name
> the aggregate whose lock lifecycle it participates in.

It is the third `super(...)` argument that goes `null`, not a payload field:

```java
public Create{Aggregate}Command(UnitOfWork unitOfWork, String serviceName, {Aggregate}Dto {aggregate}Dto) {
    super(unitOfWork, serviceName, null);  // rootAggregateId - the service mints the id
    this.{aggregate}Dto = {aggregate}Dto;
}
```

> A **bulk read filtered by a non-PK field** likewise has no single root aggregate. Pass `null`, for
> the same reason: it declares no semantic lock and no forbidden states, so the handler never
> dereferences it. Do **not** pass the filter value even when the filter is a foreign aggregate's
> id - `rootAggregateId` names the aggregate whose lock lifecycle this command joins, and a
> foreign aggregate that merely narrows the result set is not it.

Same position, same argument: `super(unitOfWork, serviceName, null)`, with the filter value carried
as an ordinary payload field beside it.

---

## Naming Conventions

| Purpose | Pattern | Example |
|---------|---------|---------|
| Read command | `Get<Xxx>Command` | `GetShipmentByIdCommand` |
| Mutate command | `<Operation><Xxx>Command` | `AddShipmentItemCommand`, `RemoveWarehouseCommand` |
| Event-driven update | `Update<Field>Command` | `UpdateUserNameCommand` |

---

## File Location

```
src/main/java/pt/ulisboa/tecnico/socialsoftware/{app}/commands/{aggregate}/
    Get<Xxx>Command.java
    <Operation><Xxx>Command.java
```

All commands for the same target aggregate live in one package under the application root (not inside a microservice package) so they can be shared across services.

---

## ServiceMapping Enum

Each application defines a `ServiceMapping` enum that maps aggregate names to their service routing strings. Use these constants when constructing commands — never hardcode string literals.

```java
public enum ServiceMapping {
    SHIPMENT("shipment"),
    WAREHOUSE("warehouse"),
    // ...
    ;
    private final String serviceName;
    ServiceMapping(String serviceName) { this.serviceName = serviceName; }
    public String getServiceName() { return serviceName; }
}
```

> **Multi-word aggregates — camelCase required:** The framework addresses the commit/abort commands for a saga's aggregates by calling `resolveServiceName(aggregateClass)`, which strips "Saga" from the simple class name and lowercases the first character. For multi-word aggregates this produces camelCase: `SagaShipmentItem` → `"shipmentItem"`. The `ServiceMapping` value **must** match this result exactly. A shortened alias (e.g. `"item"`) passes every test under the `local` profile, which does not route by service name, and breaks only under `stream` or `gRPC`, where the name selects the destination: under `stream` the commit/abort command goes to a channel nobody consumes and times out; under `gRPC` it falls back to the sending process, which may not hold the aggregate. Example of a correct entry:
> ```java
> SHIPMENT_ITEM("shipmentItem"),  // SagaShipmentItem → resolveServiceName → "shipmentItem"
> ```

Pass `ServiceMapping.SHIPMENT.getServiceName()` as the `serviceName` argument to a command constructor.

---

## Sending Commands (Functionality Layer)

Inside a saga step, dispatch a command with `commandGateway.send(...)`. The return type is `Object` — cast to the expected DTO for read commands; ignore it for mutating commands.

```java
// Read step — returns a DTO
SagaStep getWarehouseStep = new SagaStep("getWarehouseStep", () -> {
    GetWarehouseByIdCommand cmd = new GetWarehouseByIdCommand(
            unitOfWork,
            ServiceMapping.WAREHOUSE.getServiceName(),
            warehouseAggregateId);
    this.warehouseDto = (WarehouseDto) commandGateway.send(cmd);
});

// Mutate step — depends on getWarehouseStep; sets forbiddenStates for Sagas
SagaStep addShipmentItemStep = new SagaStep("addShipmentItemStep", () -> {
    AddShipmentItemCommand cmd = new AddShipmentItemCommand(
            unitOfWork,
            ServiceMapping.SHIPMENT.getServiceName(),
            shipmentAggregateId,
            this.warehouseDto);
    List<SagaAggregate.SagaState> forbiddenStates = new ArrayList<>();
    forbiddenStates.add(ShipmentSagaState.IN_UPDATE_SHIPMENT);
    SagaCommand sagaCommand = new SagaCommand(cmd);
    sagaCommand.setForbiddenStates(forbiddenStates);
    commandGateway.send(sagaCommand);
}, List.of(getWarehouseStep));
```

`setForbiddenStates` is declared on `SagaCommand`, not on `Command`, and its parameter type is
`List<SagaAggregate.SagaState>` — a `List.of(ShipmentSagaState.IN_UPDATE_SHIPMENT)` infers
`List<ShipmentSagaState>` and will not convert. [`sagas.md`](sagas.md) § Semantic Locks in Practice
owns both rules.

**Commands travel upstream only (R8).** A saga may only send commands to aggregates it depends on, never to an aggregate that depends on it — downstream aggregates learn of changes through events, not commands. See [`sagas.md`](sagas.md) § Step Ordering.

---

## Handling Commands (`@CommandHandler`)

A command is handled by a **service method annotated with `@CommandHandler`** that takes the command as
its only parameter. There is no handler class per aggregate. The annotation itself marks the method as the routing destination, which is then executed through the `CommandDispatcher` class. 

Only methods that a saga reaches through `commandGateway` are handlers. A service method called only
by an event-driven `{operation}ByEvent` method in `Functionalities` is called directly, not sent as a
command, so it keeps plain parameters plus a `UnitOfWork` and carries no annotation. A method that a
saga step **and** a ByEvent method both reach stays a handler: the ByEvent method builds its command
around its own unit of work and calls the method directly, as service tests do. See
[`events.md` § ByEvent sagaState guard](events.md#byevent-sagastate-guard).

```java
import pt.ulisboa.tecnico.socialsoftware.ms.messaging.CommandHandler;

@Service
public class ShipmentService {

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public ShipmentDto getShipmentById(GetShipmentByIdCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        Shipment shipment = (Shipment) unitOfWorkService.aggregateLoadAndRegisterRead(
                command.getShipmentAggregateId(), unitOfWork);
        return shipmentFactory.createShipmentDto(shipment);
    }

    @CommandHandler
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public void addShipmentItem(AddShipmentItemCommand command) {
        UnitOfWork unitOfWork = command.getUnitOfWork();
        // read the inputs from the command, then load / copy / mutate / register as usual
    }
}
```

### Rules

The framework checks the first two at startup and refuses to boot if either is broken. The others
are not checked as such. Break one and the failure appears at run time.

| Rule                                                                                                                                                                                                                                                                                     | If broken |
|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------|
| A `@CommandHandler` method has **exactly one parameter, a `Command` subclass**.                                                                                                                                                                                                          | Startup fails: `MISSING_COMMAND_FOR_COMMAND_HANDLER`, naming the method. |
| **One handler per command type** in a deployable.                                                                                                                                                                                                                                        | Startup fails: `DUPLICATE_COMMAND_HANDLER`, naming the command. |
| Every `Command` subclass that is sent has a handler.                                                                                                                                                                                                                                     | The send fails: `NO_HANDLER_FOUND_FOR_COMMAND`, naming the command. |
| The annotation is on a method of a **`@Service` bean**. A domain command targets one aggregate's service, the layer that owns that aggregate, so only `@Service` beans are scanned. Commit, abort and other framework commands are handled by the decorator, not by a `@CommandHandler`. | The annotation is silently ignored; the command then fails with `NO_HANDLER_FOUND_FOR_COMMAND`. |
| **Do not override** a `@CommandHandler` method in a subclass. Inheriting one unchanged is fine. A handler belongs to one domain's service, so a superclass shared by several services is not expected to hold one.                                                                       | Startup fails with a false `DUPLICATE_COMMAND_HANDLER`: the parent's and the child's method are both counted. |
| Services that implement an interface must be **proxied with CGLIB**. Spring Boot's default is CGLIB; a bare `@EnableTransactionManagement` switches such beans to JDK proxies. Use `@EnableTransactionManagement(proxyTargetClass = true)` if you declare it.                            | The first command fails with `IllegalArgumentException: object is not an instance of declaring class`. |

**Do not call a `@CommandHandler` method from another method of the same service.** Its parameter
is a command, so reusing it means constructing one. Move the shared logic into a private helper that
both methods call.

Calls from tests are the exception: service tests construct the command and call the method
directly. See [`testing.md`](testing.md) § T2.

### How a command reaches its handler

```
commandGateway.send(cmd)
  └─ transport (local / stream / gRPC)          ← routed by cmd.getServiceName()
       └─ CommandProcessor.process(cmd)          ← entry point in the receiving deployable
            └─ CommandHandlerDecorator           ← SagaCommandHandler / CausalCommandHandler
                 └─ CommandDispatcher            ← routed by cmd.getClass()
                      └─ @CommandHandler method
```

Two keys, at two levels:

- **Which deployable** — `serviceName`. In the `local` profile everything runs in one process and
  the field is not used for dispatch. Under `stream` and `gRPC`, a command whose `serviceName` equals
  the sender's `spring.application.name` is processed in place; any other is sent over the wire
  (`{serviceName}-command-channel` for stream, service discovery for gRPC). A wrong `serviceName`
  therefore only shows up in remote deployments. See the camelCase note in [§ ServiceMapping Enum](#servicemapping-enum).
- **Which method** — the command's class. At startup, `CommandHandlerRegistry` scans every `@Service`
  bean, indexes each `@CommandHandler` method by its parameter type, and enforces the rules above.
  `CommandDispatcher` looks the command's class up in that index and invokes the method through the
  bean's proxy, so `@Transactional` still applies. A handler's own exception propagates unwrapped.

`CommandProcessor` hands every command to the active `CommandHandlerDecorator` first. Under sagas
this is `SagaCommandHandler`: it verifies forbidden states, unwraps a `SagaCommand` to its payload,
registers semantic locks, and handles commit/abort itself. Despite the name, it is not a
`@CommandHandler` — it wraps them.

A bare `Command` (not a subclass) is the one type with no handler. Saga compensations send one only
so the decorator can release a semantic lock; the dispatcher returns `null` for it. Any `Command`
*subclass* without a handler is an error.

### Wiring in test configurations

The three dispatch beans must be declared once per test bean configuration
(`BeanConfigurationSagas`, and `BeanConfigurationCausal` where it exists). Nothing per aggregate:

```groovy
@Bean
CommandHandlerRegistry commandHandlerRegistry(ApplicationContext applicationContext) {
    return new CommandHandlerRegistry(applicationContext)
}

@Bean
CommandDispatcher commandDispatcher(CommandHandlerRegistry commandHandlerRegistry) {
    return new CommandDispatcher(commandHandlerRegistry)
}

@Bean
CommandProcessor commandProcessor(CommandDispatcher commandDispatcher,
                                  ObjectProvider<CommandHandlerDecorator> decoratorProvider) {
    return new CommandProcessor(commandDispatcher, decoratorProvider)
}
```

The service beans already declared for the tests are scanned like any other `@Service` bean.

### Why handlers are annotated methods

Up to simulator 3.2.0, each aggregate had a `{Aggregate}CommandHandler` class extending the abstract
class `ms.messaging.CommandHandler` (removed in 3.3.0; the name now belongs to the annotation). Its `switch` had one arm per command, and each arm only unpacked the
command's fields into a call to the service. Dispatch found that class by name, with
`getBean(serviceName + "CommandHandler")`, so every new aggregate also needed a `@Bean` with exactly
that name in each test configuration. A wrong name compiled fine and failed only at run time, on the
first command.

Since 3.3.0 the service method is the handler and the command's type is the key:

| To add | Before (3.2.0) | Now (3.3.0) |
|--------|----------------|-------------|
| A command | command class, `switch` arm, service method | command class, annotated service method |
| An aggregate | handler class, plus a `@Bean` per test configuration | nothing beyond the service |
| A routing mistake | found on the first command, at run time | malformed or duplicate handlers found at startup |

The old `switch`'s `default` arm logged and returned `null` for any command it did not know. It hid
typos, but it also quietly handled the bare `Command` sent by saga compensations. The dispatcher now
does the second explicitly and rejects the first.

---

## Known DTO Gaps and Compensating Command Steps

Some DTOs returned by upstream service commands are structurally incomplete — they carry enough data for display or membership checks but omit fields (such as `version`) that a saga needs to construct a dependent aggregate. When this happens, insert an extra command step to fetch the missing data rather than inferring or hardcoding it.

### A nested member DTO lacks `version`

A DTO nested inside an owning aggregate's DTO (e.g. `WarehouseSlotDto`, returned as part of `WarehouseDto.slots`) may not carry a `version` field. Any saga that needs to record the member aggregate's `version` when creating or modifying an aggregate that embeds a snapshot of it (e.g. `Shipment.origin`, `Shipment.items`) cannot derive the version from the membership-check step alone.

**Compensating pattern:** insert a dedicated `Get{Publisher}ByIdCommand` step immediately after the membership-check step to retrieve the full publisher DTO, which does carry `version`:

```java
// Step 1 — verify the referenced member belongs to the owner (returns WarehouseDto)
SagaStep getWarehouseStep = new SagaStep("getWarehouseStep", () -> {
    this.warehouseDto = (WarehouseDto) commandGateway.send(
            new GetWarehouseByIdCommand(unitOfWork,
                    ServiceMapping.WAREHOUSE.getServiceName(), warehouseAggregateId));
});

// Step 2 — fetch the full CarrierDto so we have the version field
SagaStep getOriginCarrierStep = new SagaStep("getOriginCarrierStep", () -> {
    this.carrierDto = (CarrierDto) commandGateway.send(
            new GetCarrierByIdCommand(unitOfWork,
                    ServiceMapping.CARRIER.getServiceName(), carrierAggregateId));
}, List.of(getWarehouseStep));
```

Name the step after the role the fetched aggregate plays in the operation (`getOriginCarrierStep` when it is the single owner-like reference, `get{Publisher}Step` when it is one of many members). The DTO returned by `Get{Publisher}ByIdCommand` carries `version` and can be passed directly to the downstream command.
