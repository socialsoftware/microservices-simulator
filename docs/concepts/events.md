# Events

## What They Are

Domain events are the mechanism for **eventual consistency** across aggregates. When an aggregate is committed, it may register one or more events. Downstream aggregates poll for those events and react by updating their local state.

## Event Classes

Located in `src/main/java/.../<appName>/events/` (e.g., `applications/{app-name}/src/main/java/.../{app}/events/`).

Each event extends `Event` from `ms.aggregate` (`pt.ulisboa.tecnico.socialsoftware.ms.aggregate.Event`) — it is a JPA `@Entity`, so the subclass must be annotated `@Entity` too:

```java
@Entity
public class CreateShipmentEvent extends Event {
    private Integer shipmentAggregateId;
    private Integer warehouseAggregateId;

    public CreateShipmentEvent(Integer shipmentAggregateId, Integer warehouseAggregateId) {
        super(warehouseAggregateId);  // publisherAggregateId
        this.shipmentAggregateId = shipmentAggregateId;
        this.warehouseAggregateId = warehouseAggregateId;
    }
}
```

**Critical:** `publisherAggregateId` (the argument to `super(...)`) must be the aggregate ID used as the **subscription anchor**. Using the wrong ID breaks event filtering.

## Publishing Events

In the publisher service's method, after modifying the aggregate:

```java
unitOfWorkService.registerEvent(new XxxEvent(entityId, anchorAggregateId), unitOfWork);
```

The event is persisted when the UoW commits.

**Choosing the anchor id.** The second argument is the **publisher aggregate id** — the id
subscribers match on. For an event about a child entity, this is the *parent aggregate's* id, not
the child's. Getting it wrong is silent: the event publishes, no subscription matches, and the
consumer never updates.

```java
// WRONG — anchored on the child entity's own id; no subscriber matches on it
unitOfWorkService.registerEvent(
        new Update{Entity}Event({entity}.getId(), {entity}.getId()), unitOfWork);

// RIGHT — anchored on the owning aggregate; the payload still carries the child id
unitOfWorkService.registerEvent(
        new Update{Entity}Event({entity}.getId(), {aggregate}.getAggregateId()), unitOfWork);
```

The subscriber side of this contract is `subscribedAggregateId` — see § EventSubscription, where the
same id must appear.

## EventSubscription

Each subscriber aggregate declares which events it watches via `getEventSubscriptions()`. Located in `microservices/<aggregate>/notification/subscribe/`.

Subscriptions live in the **downstream (consumer)** aggregate only; a publisher never subscribes to its own events and never references downstream aggregate types (R5, [`../architecture.md`](../architecture.md)). Subscribing in the wrong direction creates a cycle in the event pipeline.

```java
public class ShipmentSubscribesUpdateWarehouse extends EventSubscription {
    public ShipmentSubscribesUpdateWarehouse(ShipmentWarehouse warehouse) {
        super(warehouse.getWarehouseAggregateId(), warehouse.getWarehouseVersion(), UpdateWarehouseEvent.class.getSimpleName());
    }

    public ShipmentSubscribesUpdateWarehouse() {}
}
```

Matching is performed by the infrastructure: `EventService.getSubscribedEvents` runs a DB query on `subscribedAggregateId` and `subscribedVersion`, then re-applies the same predicate through `subscribesEvent()`. **Do not override `subscribesEvent()`** for additional filtering (e.g. checking a discriminating field for shared-anchor events). It sees only the three fields the subscription was constructed with, not the consumer's current state, and it is re-evaluated against a subscription rebuilt on every poll — so any discrimination expressed there is both state-blind and duplicated. Put it in the service-layer ByEvent method instead, where the consumer aggregate is loaded.

`subscribedAggregateId` must match `publisherAggregateId` in the event.

**`subscribedVersion`:** pass the anchor entity's current version, so that the eligible set is narrowed to events the consumer has not already folded in. The anchor entity always has one: `.claude/skills/classify-and-plan/SKILL.md` § Step 3.d gives a version field to every snapshot — an owned-entity class where the snapshot subscribes to events, an id-plus-version field pair on the aggregate itself where it does not. A missing version field is therefore a planning defect to fix at its source, not something to paper over with a `0L` default.

### A snapshot-seeded version does not exclude the events already published

`subscribedVersion` does **not** mean "events emitted after this snapshot was taken". Aggregate versions and event versions are two draws from the *same* global counter: `registerChanged` takes one tick and stamps it on the aggregate, then `registerEvent` takes another and stamps it on the event. A publisher that commits and then publishes therefore emits an event whose `publisherAggregateVersion` is strictly **greater** than the aggregate version that same operation committed — and that aggregate version is what a fetched `{Publisher}Dto` carries into the consumer's snapshot.

Since `EventRepository.findUnprocessedEvents` keeps events with `publisherAggregateVersion > subscribedVersion`, a consumer seeded from a DTO stays eligible for every event the publisher emitted up to and including the commit that produced that DTO. **This backlog is expected behaviour, not a defect to work around.** Consequences to design for:

- **The consumer's first poll drains the backlog**, not just the event under consideration. Handlers must therefore be idempotent under re-application of a payload already folded in.
- **A stale payload can overwrite a fresher cached value, inside a single poll.** `EventRepository.findUnprocessedEvents` orders the batch `timestamp DESC` and `EventPoller` hands the whole batch to the handler in that order, so the newest event is applied first and an older one reaches the consumer immediately afterwards. Advancing the cached publisher version (below) does not prevent this on its own — the ByEvent mutation must also **reject** an event that does not advance that version (§ "Reject an event that does not advance the cached version").
- **T3 subscription tests must drain the backlog in `given:`**, before capturing the `versionBefore` the "reflects event" assertion compares against. Call `eventPoller.poll({Consumer}, {EventName})` once at the end of setup — where a fixture helper creates the publisher in several commits, give that drain its own named private helper so the reason survives. Without the drain, the fixture's own event moves the cached version before the test fires anything, and the assertion cannot tell the two apart.

## Handling Events (`@EventHandler`)

An event is handled by a **`{Consumer}Functionalities` method annotated with `@EventHandler`** that
takes the consumer's aggregate id and the event. The class names its consumer aggregate type once,
with `@EventConsumer`. There is no handler, polling or processing class per aggregate. The annotation
itself marks the method as the destination, and the simulator polls for it through the `EventPoller`
class.

The handler is the consumer's `{operation}ByEvent` method: it unpacks the event, opens its own unit of
work, and calls the service directly, never through `commandGateway`. See
[§ ByEvent sagaState guard](#byevent-sagastate-guard).

```java
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventConsumer;
import pt.ulisboa.tecnico.socialsoftware.ms.notification.EventHandler;

@Service
@EventConsumer(Shipment.class)
public class ShipmentFunctionalities {

    @EventHandler
    public void updateWarehouseNameByEvent(Integer shipmentAggregateId, UpdateWarehouseNameEvent event) {
        Integer warehouseAggregateId = event.getWarehouseAggregateId();
        String warehouseName = event.getUpdatedName();
        Long warehouseVersion = event.getPublisherAggregateVersion();
        SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork();
        Shipment shipment = (Shipment) unitOfWorkService.aggregateLoadAndRegisterRead(shipmentAggregateId, unitOfWork);
        if (!GenericSagaState.NOT_IN_SAGA.equals(((SagaAggregate) shipment).getSagaState())) {
            return;
        }
        shipmentService.updateWarehouseName(shipmentAggregateId, warehouseAggregateId, warehouseName,
                warehouseVersion, unitOfWork);
        unitOfWorkService.commit(unitOfWork);
    }

    @EventHandler
    public void removeForDeletedWarehouseByEvent(Integer shipmentAggregateId, DeleteWarehouseEvent event) {
        // same shape; a removal takes no version (§ "Advance the cached publisher version")
    }
}
```

The first parameter is the id of the consumer aggregate whose subscription matched; the second is
the event.

### Rules

The framework checks the first five at startup and refuses to boot if any is broken. The others
are not checked as such. Break one and the failure appears at run time, or not at all.

| Rule | If broken |
|------|-----------|
| A class with `@EventHandler` methods is annotated **`@EventConsumer({Consumer}.class)`**. | Startup fails: `MISSING_EVENT_CONSUMER_FOR_EVENT_HANDLER`, naming the class. |
| `{Consumer}` is an **`@Entity` aggregate type**, not `Aggregate` itself. Name the base type (`Shipment`): it covers the rows of every consistency profile (`SagaShipment`, `CausalShipment`). | Startup fails: `INVALID_EVENT_CONSUMER`, naming the type. |
| An `@EventHandler` method has **exactly two parameters, `(Integer consumerAggregateId, XxxEvent event)`**, where `XxxEvent` is a concrete `Event` subclass. Events are polled by their exact type, so a handler of an abstract type would never run. | Startup fails: `INVALID_EVENT_HANDLER_SIGNATURE`, naming the method. |
| **One handler per (consumer type, event type)** in a deployable. A handler inherited from a superclass, or overridden in a subclass, counts once: only the most specific declaration is registered. | Startup fails: `DUPLICATE_EVENT_HANDLER`, naming the pair. |
| A `Functionalities` bean behind a **JDK proxy** declares its `@EventHandler` methods **on the proxied interface**, as for `@CommandHandler` ([`commands.md` § Rules](commands.md#rules)). | Startup fails: `EVENT_HANDLER_NOT_INVOCABLE`, naming the method. |
| `{Consumer}` is an entity of the **deployable's own persistence unit**. | Every poll fails: `EVENT_CONSUMER_NOT_MANAGED`, naming the type. The failure is logged and the task keeps running. |
| Every event type the consumer **subscribes to** in `getEventSubscriptions()` has a handler. | One `WARN` per (consumer type, event type), the first time a poll meets such a subscription; those subscriptions are skipped. |
| The annotations are on a **`@Service` bean**. Only `@Service` beans are scanned. | The annotations are silently ignored; the consumer's events are never handled. |
| **One consumer type per aggregate hierarchy** for a given event: `Shipment`, never also `SagaShipment`. The consumer's rows are read polymorphically, so both would read the same rows. | Each event is handled twice per consumer aggregate. |
| Event class **simple names are unique** in the application. Subscriptions name the event type by its simple name. | Two event classes with the same simple name match each other's subscriptions. |

**Do not call an `@EventHandler` method from another method.** Its parameter is an event, so reusing
it means constructing one. Move the shared logic into the service method that both call.

Calls from tests go through `EventPoller` instead. See [§ Wiring in test configurations](#wiring-in-test-configurations).

### How an event reaches its handler

```
unitOfWorkService.registerEvent(event, uow)       ← publisher's service; saved on commit
  ...
EventPollingScheduler                              ← one task per (consumer type, event type), every 1000 ms
  └─ EventPoller.poll(consumerType, eventType)
       ├─ SubscriberAggregateReader                ← consumer ids, then each one's subscriptions
       ├─ EventService.getSubscribedEvents(sub)    ← new events matching one subscription
       └─ @EventHandler method                     ← once per (consumer aggregate, event)
```

Two keys, at two levels:

- **Which consumer aggregates** — the subscriptions. `SubscriberAggregateReader` reads the ids of
  every aggregate of the consumer type, then `getEventSubscriptions()` from the latest `ACTIVE`
  version of each. An aggregate with no active version subscribes to nothing. Subscriptions of other
  event types are skipped, and `EventService` returns the events that match the rest
  ([§ EventSubscription](#eventsubscription)).
- **Which method** — the (consumer type, event type) pair. At startup, `EventHandlerRegistry` scans
  every `@Service` bean, indexes each `@EventHandler` method by its class's `@EventConsumer` and its
  event parameter's type, and enforces the rules above. `EventPoller` looks the pair up in that index
  and invokes the method through the bean's proxy. A handler's own exception propagates unwrapped.

`EventPollingScheduler` schedules one task per registered pair on Spring's `TaskScheduler`, each with a
fixed delay of 1000 ms. A failing poll is logged and its task keeps running, as with
Spring's `@Scheduled`. `/scheduler/stop` cancels every task and `/scheduler/start` schedules them
again; both are idempotent.

### Wiring in test configurations

The three polling beans must be declared once per test bean configuration
(`BeanConfigurationSagas`, and `BeanConfigurationCausal` where it exists). Nothing per aggregate:

```groovy
@Bean
EventHandlerRegistry eventHandlerRegistry(ApplicationContext applicationContext) {
    return new EventHandlerRegistry(applicationContext)
}

@Bean
SubscriberAggregateReader subscriberAggregateReader() {
    return new SubscriberAggregateReader()
}

@Bean
EventPoller eventPoller(EventHandlerRegistry eventHandlerRegistry,
                        SubscriberAggregateReader subscriberAggregateReader, EventService eventService) {
    return new EventPoller(eventHandlerRegistry, subscriberAggregateReader, eventService)
}
```

The `Functionalities` beans already declared for the tests are scanned like any other `@Service`
bean. `EventPollingScheduler` is **not** declared, so nothing polls on its own. A test polls
explicitly, and the call is synchronous and runs exactly one handler:

```groovy
eventPoller.poll(Shipment, UpdateWarehouseNameEvent)
```

See [`testing.md`](testing.md) § T3.

### Why handlers are annotated methods

Up to simulator 3.2.0, each consumer aggregate had three classes. A `{Consumer}EventHandling` bean had
one `@Scheduled` method per event type, and each asked `EventApplicationService` to deliver that type's
events to a `{Consumer}EventHandler`, a subclass of `ms.aggregate.EventHandler` (removed in 3.3.0; the name now belongs to the annotation).
Its `instanceof` chain had one arm per event, and each arm only forwarded the event to a
`{Consumer}EventProcessing` method, which unpacked it into a call to the `ByEvent` method. Each class
also needed a `@Bean` in every test configuration, and the polling bean had to implement the
`EventHandling` marker interface. Omitting it compiled, ran and passed every test, and left the bean
invisible to `/scheduler/stop`.

Since 3.3.0 the `ByEvent` method is the handler and the (consumer type, event type) pair is the key:

| To add | Before (3.2.0) | Now (3.3.0) |
|--------|----------------|-------------|
| An event reaction | `@Scheduled` method, `instanceof` arm, `EventProcessing` method, `ByEvent` method | annotated `ByEvent` method |
| A consumer aggregate | three classes, plus three `@Bean`s per test configuration | `@EventConsumer` on its `Functionalities` |
| A wiring mistake | a missing arm or marker found by a test, or not at all | malformed or duplicate handlers found at startup; a subscription with no handler logged |

The old `instanceof` chain silently dropped any event it had no arm for. The poller now warns about
it once per (consumer type, event type).

## Naming Conventions

| Layer | Pattern | Example |
|-------|---------|---------|
| Event class | `XxxEvent` | `CreateShipmentEvent` |
| Subscription | `ConsumerSubscribesXxx` | `ShipmentSubscribesUpdateWarehouse` |
| Handler method | `{operation}ByEvent`, on `{Consumer}Functionalities` | `updateWarehouseNameByEvent` |

## Canonical Wiring Snippet

Use this exact pattern in all skills and implementations. All skill files must reference this snippet rather than defining their own variant.

### Event class
```java
@Entity
public class <EventName> extends Event {
    private Integer entityAggregateId;
    private Integer anchorAggregateId;

    public <EventName>(Integer entityAggregateId, Integer anchorAggregateId) {
        super(anchorAggregateId);  // publisherAggregateId = subscription anchor
        this.entityAggregateId = entityAggregateId;
        this.anchorAggregateId = anchorAggregateId;
    }
    // getters only — no setters
}
```

**`publisherAggregateId`** (passed to `super(...)`) must be the **subscription anchor** — the owning/parent aggregate ID used for version tracking. For a child entity event, this is the parent aggregate's ID, not the child entity's ID.

### Subscription class
```java
public class <Consumer>Subscribes<Xxx> extends EventSubscription {
    public <Consumer>Subscribes<Xxx>(SomeRef ref) {
        super(ref.getAnchorAggregateId(), ref.getAnchorVersion(), <EventName>.class.getSimpleName());
    }

    public <Consumer>Subscribes<Xxx>() {}
}
```

`subscribedAggregateId` (from the `super(...)` call) must match `publisherAggregateId` used in the event constructor. Do not override `subscribesEvent()` to filter — use the service-layer ByEvent method, per § EventSubscription.

### Handler method

One `@EventHandler` method per subscribed event type, on the consumer's `{Consumer}Functionalities`
(§ Handling Events):

```java
@Service
@EventConsumer({Consumer}.class)
public class {Consumer}Functionalities {

    @EventHandler
    public void {operation}ByEvent(Integer aggregateId, <EventName> event) {
        // unpack, then the § ByEvent sagaState guard shape
    }

    // Removal / invalidation events take no version — the cached row does not survive
    // the mutation, so there is nothing to stamp. See § "Advance the cached publisher version".
    @EventHandler
    public void removeFor<Publisher>ByEvent(Integer aggregateId, <DeleteEventName> event) {
        // unpack event.get<Publisher>AggregateId(), then the same guard shape
    }
}
```

The `ByEvent` suffix is **mandatory** — see § ByEvent sagaState guard below. Calling the saga
`Functionalities` method from a handler instead creates a circular saga loop.

`aggregateId` is the consumer aggregate's ID (the aggregate whose subscription matched). The handler unpacks the event, opens its own UoW, loads the consumer aggregate, checks `sagaState != NOT_IN_SAGA` (skipping the update if the aggregate is mid-saga to avoid conflicting with its in-progress state), calls the service method that applies the cached-field update and registers the new version changed — which invariant-checks it — and commits.

---

### ByEvent sagaState guard

For every event that mirrors an operation also exposed as a saga `Functionalities` method (e.g., `updateWarehouseName`, `removeShipmentFromWarehouse`), add a separate `{operation}ByEvent` method to `<Consumer>Functionalities`. It opens its own `UnitOfWork`, loads the aggregate to evaluate the guard, delegates the cached-field change to the service, and commits — **without starting a new saga**.

```java
@EventHandler
public void {operation}ByEvent(Integer aggregateId, <EventName> event) {
    {FieldType} {field} = event.get{Field}();
    Long {publisher}Version = event.getPublisherAggregateVersion();
    SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork();
    {Consumer} aggregate = ({Consumer}) unitOfWorkService.aggregateLoadAndRegisterRead(aggregateId, unitOfWork);
    if (!GenericSagaState.NOT_IN_SAGA.equals(((SagaAggregate) aggregate).getSagaState())) {
        return;  // skip — aggregate is mid-saga; avoid conflicting with in-progress state
    }
    {consumer}Service.{operation}(aggregateId, {field}, {publisher}Version, unitOfWork);
    unitOfWorkService.commit(unitOfWork);
}
```

The `Long {publisher}Version` argument to the service method is mandatory for every mutation that leaves the cached row in
place, and absent for one that removes it — see § "Advance the cached publisher version" below for
which is which. Where the event carries several payload fields, they all sit between `aggregateId` and
the version, which stays last before the `UnitOfWork`.

**The service method takes the aggregate id, not the loaded aggregate.** This section owns that
signature. Every service method reached only from a ByEvent method is `(Integer aggregateId, ..., UnitOfWork unitOfWork)`,
with no `@CommandHandler`: the ByEvent method calls it directly, never through `commandGateway`. A
method a saga also reaches takes its command instead, and the ByEvent method builds that command
([`commands.md`](commands.md#handling-commands-commandhandler) § Handling Commands). Either way the service method loads its own aggregate, which is what lets it mutate a factory copy rather than the instance the
caller holds ([`service.md`](service.md) § Copy-on-Write Rule). The load in the ByEvent method exists
to evaluate the guard.

**Why not call the saga `Functionalities` method from an `@EventHandler`?** Saga methods set a semantic lock (`sagaState`) and trigger compensations; calling them from an event handler creates a circular saga loop (the saga emits another event → handler fires again → infinite loop). The `ByEvent` method sidesteps this by talking directly to the service layer.

**Where the guard goes.** Put the `sagaState != NOT_IN_SAGA` check inside the `{operation}ByEvent` method **after the load** — not in the shared service method. If the guard lived in a service method that is also called from saga steps on the same aggregate, those saga steps would silently be skipped.

**Every cached publisher version is a `Long`.** The field on the cached sub-entity, the service-method parameter carrying it and any local holding it are all `Long`, because `Event.getPublisherAggregateVersion()` returns `Long` and `EventSubscription`'s constructor is `(Integer subscribedAggregateId, Long subscribedVersion, String eventType)`. `Aggregate.version` is likewise `Long` ([`aggregate.md`](aggregate.md) § Key Fields). Only aggregate *ids* are `Integer`.

**Advance the cached publisher version.** A ByEvent mutation that leaves the cached row in place must stamp the cached publisher version from `event.getPublisherAggregateVersion()` alongside whatever payload fields it applies — not only in the version-carries-no-payload case shown in `.claude/skills/implement-aggregate/session-d.md`. The service method takes the version as a parameter and sets it on the cached entity in the same mutation:

```java
public void set{Entity}{Field}(Integer aggregateId, Integer {entity}AggregateId,
                               {FieldType} {field}, Long {entity}Version, UnitOfWork unitOfWork) {
    {Consumer} old{Consumer} = ({Consumer}) unitOfWorkService
            .aggregateLoadAndRegisterRead(aggregateId, unitOfWork);
    {Consumer} new{Consumer} = {consumer}Factory.create{Consumer}Copy(old{Consumer});
    // ... locate the cached entity on new{Consumer} ...
    cached.set{Field}({field});
    cached.set{Entity}Version({entity}Version);
    unitOfWorkService.registerChanged(new{Consumer}, unitOfWork);
}
```

Without it the subscription's `subscribedVersion` never moves, the same event stays eligible on every subsequent poll, and the backlog described in § "A snapshot-seeded version does not exclude the events already published" never converges. It is also what makes the T3 "reflects event" assertion meaningful for a re-affirming payload.

**The exception: mutations that do not leave a cached row.** A ByEvent method that removes the cached
sub-entity from its collection, or calls `copy.remove()` on the whole consumer (§ Cascade Invalidation
Pattern), takes **no** version parameter and stamps nothing — there is no surviving row to carry it,
and no backlog can build up: `getEventSubscriptions()` constructs one subscription per cached row, so
removing the row removes the subscription with it, and `copy.remove()` takes the consumer out of
`ACTIVE`, which drops every subscription it declares. The redelivery loop that the version guards
against cannot occur where there is no longer a subscription to redeliver against.

Apply this test rather than the shape of the event name: **does a cached row survive this mutation?**
If yes, the version parameter is mandatory; if no, it must be absent.

**Reject an event that does not advance the cached version.** Stamping the version is only half the
rule. Before applying any payload field, compare the incoming version against the one already cached
on the row and return **without** `registerChanged` when it does not advance:

```java
{CachedEntity} cached = find{CachedEntity}(new{Consumer}, {publisher}AggregateId);
if (cached == null) {
    return;
}
if (cached.get{Publisher}Version() != null && cached.get{Publisher}Version() >= {publisher}Version) {
    return;   // stale or replayed event
}
cached.set{Field}({field});
cached.set{Publisher}Version({publisher}Version);

unitOfWorkService.registerChanged(new{Consumer}, unitOfWork);
```

Without it a consumer that drains a two-event backlog ends the poll holding the *older* payload, per
§ "A snapshot-seeded version does not exclude the events already published" above, and the newer
event becomes eligible again on the next poll — so the projection oscillates and gains a version each
time round instead of quieting down.

**The guard lives in the service method, not beside the `sagaState` guard.** Put it after the
copy-on-write load and after the check that the cached row exists. The two guards look alike and sit
in different layers for opposite reasons: the `sagaState` guard must stay out of the service because
saga steps call the same service method and the guard would silently skip them, whereas the version
guard needs the cached row the service has already located, and a service method that takes a
publisher version is reached from the event path only.

**`>=`, not `>`.** An event carrying the version already cached has been folded in; re-applying it
writes a new aggregate version for no change, which is the redelivery loop this rule exists to close.

**Returning without `registerChanged` is the point** — a rejected event must leave no new aggregate
version behind. Where one event writes several cached rows for the same publisher, guard each row on
its own version and skip `registerChanged` only when the event advanced none of them.

**When to skip the `sagaState` guard.** The version guard above is never skipped; this paragraph is
about the saga-state one only. Apply the test: **skip it only when the cached field the event
writes is one that no saga step of this aggregate ever writes.** The guard exists to stop an event
from overwriting a value an in-flight saga is mid-way through setting; where no saga touches that
field, there is nothing to conflict with and the event must apply. Where any saga step does write it,
the guard is mandatory — that includes every standard cached-field update and sub-entity removal.

For whole-consumer invalidation via `copy.remove()`, apply the guard unless a T3 subscription test
(`<Consumer>InterInvariantTest`) explicitly requires processing during an in-flight saga on the same
aggregate.

---

## Cascade Invalidation Pattern

A consumer aggregate that processes a deletion event and becomes non-functional should both mark itself deleted **and** publish its own outbound event so its downstream consumers can react.

**When to use:** when the ByEvent method for a deletion event calls `copy.remove()` on the consumer (see `implement-aggregate/session-d.md` — "Deletion events: remove() on the whole consumer"). Simply marking the consumer `DELETED` and committing is not enough if other aggregates cache references to it.

**Steps:**

1. In the ByEvent service method, after calling `copy.remove()`, register an outbound invalidation event:

```java
// In {Consumer}Service.{operation}ByEvent(...)
copy.remove();
unitOfWorkService.registerEvent(new Invalidate{Consumer}Event(copy.getAggregateId()), unitOfWork);
```

2. Define `Invalidate{Consumer}Event` with `publisherAggregateId` set to the consumer's own aggregate ID:

```java
public class Invalidate{Consumer}Event extends Event {
    public Invalidate{Consumer}Event(Integer consumerAggregateId) {
        super(consumerAggregateId);  // publisherAggregateId = this aggregate's ID
    }
}
```

3. Downstream aggregates that cache a reference to `{Consumer}` declare the subscription and route the event into a ByEvent method, exactly as for any other subscribed event:

```java
// In {Downstream}.getEventSubscriptions() — anchored to the cached {Consumer}'s aggregate id
eventSubscriptions.add(new {Downstream}SubscribesInvalidate{Consumer}(this.get{Consumer}()));

// In {Downstream}Functionalities (@EventConsumer({Downstream}.class)) — the § ByEvent sagaState guard shape
@EventHandler
public void invalidate{Consumer}ByEvent(Integer aggregateId, Invalidate{Consumer}Event event) {
    SagaUnitOfWork unitOfWork = unitOfWorkService.createUnitOfWork();
    {Downstream} aggregate = ({Downstream}) unitOfWorkService.aggregateLoadAndRegisterRead(aggregateId, unitOfWork);
    if (!GenericSagaState.NOT_IN_SAGA.equals(((SagaAggregate) aggregate).getSagaState())) {
        return;
    }
    {downstream}Service.invalidate{Consumer}(aggregateId, unitOfWork);
    unitOfWorkService.commit(unitOfWork);
}
```

**Which branch the service method takes** is decided by whether the downstream aggregate can still function without the invalidated reference:

- **It only caches the reference** → remove the cached sub-entity from its collection and `registerChanged` the copy. The cascade stops here; no outbound event.
- **It is itself non-functional without the reference** → `copy.remove()` plus its own `registerEvent(new Invalidate{Downstream}Event(...))`, i.e. step 1 again one level down. The cascade continues.

**Key invariant:** the outbound invalidation event must use the consumer's own aggregate ID as `publisherAggregateId` so that downstream `EventSubscription` instances anchored to that ID receive it. This is the same rule that applies to all events: `super(anchorAggregateId)` must match the `subscribedAggregateId` of the downstream subscriber.