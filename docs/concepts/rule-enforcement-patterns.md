# Rule-Enforcement Patterns

This document is for **AI agents and developers**. It defines the five patterns used to enforce domain rules, and provides a decision guide for classifying each rule into the correct pattern before writing any code.

Human domain experts define the rules in the domain model template (`{App}-domain-model.md`). The AI agent's job is to read those rules and decide *how* to implement them — not to invent or change the rules themselves.

---

## Quick Reference (AI Agent Entry Point)

### Enforcement Patterns (produce explicit code)

| Rule type | Pattern | Implemented by | Consistency |
|-----------|---------|----------------|-------------|
| Single-aggregate state rule (§3.1) | P1 | `verifyInvariants()` in aggregate | Strong |
| Synchronous service-level check (own-table uniqueness OR saga-assembled DTO validation) | P3 | service guard in `*Service.java` | Strong |
| Cache state from another aggregate (no blocking) | P2 | `getEventSubscriptions()` + event handler chain | Eventual |

### Saga-Structural Guarantees (no P1–P3 enforcement code)

| Rule characteristic | Pattern | Code added? | Where it lives |
|---------------------|---------|-------------|----------------|
| Precondition implicit in saga fetch query (query fails if unmet) | P4a | None | saga data-assembly step |
| Invariant holds because same value is passed to two aggregates in the same saga | P4b | None | saga construction |

---

## Decision Guide

### Step 1 — Classify §3.1 rules (single-entity)

Every rule in §3.1 of the domain model involves only fields of a single **entity**. The domain model
is a plain domain and knows nothing about aggregates; the shortcut below holds anyway, because §1 of
the aggregate grouping places every entity in exactly one aggregate, so a single-entity rule is
always a single-aggregate rule.

→ **Always P1 — implement as an intra-invariant inside `verifyInvariants()`.**

### Step 2 — Classify §3.2 rules (cross-entity)

> **Which pattern a §3.2 rule gets is a function of the grouping, not of the domain model.** The
> domain model states each rule once, as a standing invariant, and says nothing about how it is
> enforced. The same rule is P1 under a grouping that co-locates its entities, P2 under one that
> splits them and propagates, and P3 or P4 under one that splits them and checks at operation time.
> The grouping names no pattern per rule: `/classify-and-plan` answers each question below from the
> grouping's §1 partition, §2 snapshots, §3.a policy and §4 events, and from the domain's §4
> functionalities (its Step 4 says which section answers which question). A second grouping over the same domain model is expected
> to produce a different classification for the same rule name, and that is the mechanism working,
> not a contradiction.

For each rule in §3.2, follow the flowchart below in order:

```
Does the rule involve only data that lives inside a SINGLE aggregate
(including its cached snapshot fields)?
  YES → P1 — implement in verifyInvariants()
  NO  → continue ↓

Is the precondition implicit in a saga fetch query?
(the query fails when the precondition is unmet — no explicit service check needed)
  YES → P4a — Construction Prerequisite — no enforcement code
  NO  → continue ↓

Is the invariant guaranteed because the saga passes the same value
to two aggregates?
  YES → P4b — Construction Invariant — no enforcement code
  NO  → continue ↓

Is the check a synchronous service-level guard?
  (own-table uniqueness, OR validation of a DTO assembled by a saga step — both enforced in *Service.java)
  YES → P3 — service guard
  NO  → continue ↓

Eventually consistent (~1 s lag) is acceptable?
  YES → P2 — inter-invariant (event subscription + handler chain)
  NO  → re-classify as P3 (add a saga data-assembly step to fetch the needed data as a DTO,
        then validate it inside the service method)
```

**A rule the grouping repairs by an event is P2, even when an earlier branch also applies.** Under a
cascade, a split rule is usually both established by a saga fetch when the operation runs (P4a or
P3) and repaired by an event afterwards. `plan.md` records one pattern per rule, and it is P2; the
operation-time check is kept, and listed under the aggregate's cross-aggregate prerequisites, so
session `c` builds it and session `d` builds the subscription.

### Step 3 — P2 rules never block operations

A P2 inter-invariant is eventually consistent. It may only **cache state** in the consumer aggregate — no operation is blocked based on that cached state.

If you concluded that a rule belongs at P2 but also requires blocking an operation, re-classify:
- Blocking must be synchronous → **P3** (add a saga data-assembly step if the data lives in another aggregate; validate it in the service method).
- True eventual consistency is acceptable → **P2**; no guard is added.

The P2→P3 rewrite in full. The cached snapshot is *not* what the guard reads — a saga step fetches
the value fresh, and the service validates the parameter it was handed:

```java
// P2 (cache only) — the consumer mirrors the field, and nothing reads it to decide anything.
public void {operation}ByEvent(Integer aggregateId, {FieldType} {field}, Long {publisher}Version) {
    // ... load, delegate to the service, commit
}

// P3 (blocking) — the saga adds a data-assembly step before the lock step ...
SagaStep get{Publisher}Step = new SagaStep("get{Publisher}Step", () -> {
    this.{publisher}Dto = ({Publisher}Dto) commandGateway.send(
            new Get{Publisher}ByIdCommand(unitOfWork,
                    ServiceMapping.{PUBLISHER}.getServiceName(), {publisher}AggregateId));
});

// ... and the service validates the DTO it receives, before any mutation.
@CommandHandler
@Transactional(isolation = Isolation.SERIALIZABLE)
public void {operation}({Operation}Command command) {
    {Publisher}Dto {publisher}Dto = command.get{Publisher}Dto();
    if (!{publisher}Dto.is{Condition}()) {
        throw new {AppClass}Exception({AppClass}ErrorMessage.{RULE_CONSTANT});
    }
    // ... load, copy, mutate the copy, registerChanged
}
```

Keep the P2 subscription as well if the consumer genuinely needs the cached copy for a P1 rule or a
read. P2 and P3 are not mutually exclusive — what the re-classification forbids is *deciding* from
the cached value.

### Step 4 - When plan.md is silent

`plan.md` is the spec (`docs/concepts/testing.md` § Spec-First Ordering). When it *disagrees* with
the implementation, the implementation is the bug. When it is **silent** - it fixes no behaviour for
the case in front of you - the cases below carry a **mandatory** default. Apply the matching one; do
not halt, and do not invent a rule of your own. Only a silence matching none of them is a Type 2 halt
under `AGENTS.md` § "Harness evolution".

Every default here ends the same way: **the constant or predicate it settles is added to the target
aggregate's `plan.md` rule list**, so T2/T4 can cite it through the `// Spec:` convention, and the
addition is noted in the session retro. The behaviour is not specified until the rule list names it.

#### Case A - unspecified out-of-domain input to a write method

A write method may be handed an argument that is syntactically valid but names something outside the
target aggregate's domain - e.g. `{Op}({Aggregate}AggregateId, {Entity}AggregateId, ...)` where the
`{Entity}` is not one of the entities this `{Aggregate}` holds. When `plan.md` and the domain model
are **silent** about that case, do not halt and do not invent a rule: apply this ordered default,
which is the P4a-over-P3 preference of § P3 applied to an input no rule mentions.

1. **A saga fetch already targets it → P4a, no explicit guard.** If the functionality's saga fetches
   the target and that fetch is keyed so it fails on an out-of-domain id, the fetch failing *is* the
   enforcement. Discharge the § P4 documentation obligation with a comment at the saga step; add
   nothing to the service.

   ```java
   // Fetching this DTO enforces the precondition implicitly.
   // If the precondition is not met, the command throws and the saga aborts - {RULE_NAME}.
   {Target}Dto {target}Dto = ({Target}Dto) commandGateway.send(
       new Get{Target}By{Key}Command(unitOfWork, ServiceMapping.{TARGET}.getServiceName(), ...));
   ```

2. **The target is an entity owned by this aggregate → P3 service guard.** An owned entity is
   resolved from the aggregate's own collection, so there is no saga fetch that could fail. Resolve
   it, and throw a named constant when the lookup finds nothing - **before any mutation**, alongside
   the other P3 guards.
3. **Record the constant in the target aggregate's `plan.md` rule list**, so T2/T4 can cite it
   through the `// Spec:` convention (`docs/concepts/testing.md` § Spec-First Ordering), and note the
   addition in the session retro. The guard is not specified until the rule list names it.
4. **Only halt and ask the human when neither 1 nor 2 fits** - for instance when the target belongs
   to another aggregate and no saga step fetches it, so the choice between adding a fetch and adding
   a guard is a real design decision.

```java
@CommandHandler
public void {op}({Op}Command command) {
    Integer {entity}AggregateId = command.get{Entity}AggregateId();
    {Aggregate} new{Aggregate} = {aggregate}Factory.create{Aggregate}Copy(old{Aggregate});

    {OwnedEntity} {entity} = find{OwnedEntity}(new{Aggregate}, {entity}AggregateId);
    if ({entity} == null) {
        throw new {App}Exception({ENTITY}_NOT_IN_{AGGREGATE});
    }
    // proceed with the mutation
}
```

Silently ignoring the call is **not** the default. The no-op idiom belongs to event handlers, where a
subscriber legitimately receives events it does not care about; a write method invoked with an
out-of-domain target is a caller error and must be observable.

#### Case B - a read functionality's filter predicate stated only in prose

`plan.md` may name a read functionality and describe its result set in words - "the {Aggregate}s
still {adjective}", "the ones that have {verb}ed" - while the aggregate carries several fields any of
which could carry that meaning. The candidate predicates differ in observable result set, so the
choice is not free.

1. **Prefer the reading under which the specified result sets partition.** When `plan.md` specifies
   two or more reads over the same aggregate whose descriptions are complements in ordinary language
   (`Get{Adjective}{Aggregate}s` / `Get{OppositeAdjective}{Aggregate}s`), choose the pair of
   predicates that is mutually exclusive over the aggregates the domain admits. A reading that lets
   one aggregate appear in both lists, or in neither by accident, is wrong on the spec's own terms.
2. **A field the descriptions do not mention stays outside every result set** unless `plan.md` says
   otherwise - a state flag neither description names (a cancellation, a soft delete) excludes the
   aggregate from both sides rather than being folded into one.
3. **Record the chosen predicate in the target aggregate's `plan.md` rule list**, per the rule above,
   in the terms the query will use.
4. **Halt only when no reading partitions** - when the descriptions genuinely overlap, or when the
   aggregate has no field that could carry one of them.

#### Case C - a quantity the saga cannot satisfy

`plan.md` may require an operation to assemble a caller-supplied number of items from a source that
may hold fewer - "draws `{n}` {Entity}s from the {Aggregate}'s {collection}" - and name no constant
for the shortfall.

1. **Throw on a named constant.** The shortfall is a caller error against a stated quantity, so it is
   observable: add `{AGGREGATE}_NOT_ENOUGH_{ENTITIES}` to the rule list and throw it.
2. **Never truncate and never pad.** Returning fewer items silently, or filling from outside the
   named source, produces an aggregate that satisfies no rule anyone wrote and cannot be asserted
   against.
3. **Guard it in the service, not in the saga step**, per § Common Mistakes to Avoid ("Never validate
   cross-aggregate constraints in saga code"): the saga passes the assembled collection to its own
   service method, which counts and throws before any mutation.

### Common Mistakes to Avoid

**Do not duplicate a rule across patterns.**
Once a rule is placed at P1, do not also add it at P3. P1 fires on every commit regardless of which operation caused the change — this is the canonical single location for single-aggregate invariants.

**P2 never blocks operations.**
A P2 check caches state only. If you find yourself wanting to block based on a P2 cached value, use P3 instead.

**Do not call `DateHandler.now()` inside `verifyInvariants()`.**
Use the `lastModifiedTime` field stamped at mutation time (see P1 temporal variant below). Direct use of `DateHandler.now()` makes the check non-idempotent.

**Never validate cross-aggregate constraints in saga code.**
If you need data from another aggregate to enforce a constraint, either (1) structure the saga command so it fails naturally when the precondition is unmet (P4a — preferred), or (2) pass the assembled DTO to your own service method and validate it there (P3). Putting the validation logic directly inside a saga step is wrong: it couples coordination code to domain rules and bypasses the transactional boundary of the service layer.

---

## P1 — Intra-Invariant

**Use when:** The predicate reads only fields owned by a single aggregate — either scalar fields, collections the aggregate directly manages, or cached snapshot fields (denormalised copies of external state stored inside the aggregate).

**Centralization principle:** P1 is the canonical home for aggregate-state invariants. Because `verifyInvariants()` runs on every commit, a P1 check fires uniformly across all operations, eliminating the need to repeat the same logic in service guards or saga steps. **If a rule fits P1, define it only there — do not add the same check at another pattern.**

> **Restriction:** Mutation methods (`add()`, `remove()`, setters) must **not** throw domain exceptions. All state-consistency rules must be placed in `verifyInvariants()`. Throwing from a mutation method bypasses the centralized check and may leave the aggregate in an inconsistent in-memory state when the UoW has already partially applied mutations.

**Implementation recipe:**

1. Add a private boolean method per predicate:
   ```java
   private boolean invariantFieldOrdering() {
       return this.startDate.isBefore(this.endDate);
   }
   ```

2. Override `verifyInvariants()`, AND all predicates together, throw on failure:
   ```java
   @Override
   public void verifyInvariants() {
       if (!(invariantFieldOrdering() && invariantOtherRule())) {
           throw new {App}Exception({EXCEPTION_CONSTANT}, getAggregateId());
       }
   }
   ```

3. The framework calls `verifyInvariants()` after every write (in `SagaUnitOfWorkService`). No manual call needed.

**Exception pattern:** Each invariant has its own `if` block and throws the most descriptive domain-specific exception available. Use `INVARIANT_BREAK` only if no domain-specific constant fits.

**Comparing against a fixed value:** a predicate that tests a field against a literal some write functionality assigns (rather than against another field, or against a threshold the domain model states) reads it from `{App}DomainConstants` in the shared `microservices/domain/` package. The literal is never inlined here and never declared on the aggregate, because the aggregate that writes it and the aggregate whose predicate reads it are usually different ones. See `.claude/skills/implement-aggregate/session-a.md` § "Domain sentinel constants".

   ```java
   private boolean invariantCarrierIsAssigned() {
       return !this.carrierName.equals({App}DomainConstants.UNASSIGNED);
   }
   ```

### Variant: temporal immutability via `lastModifiedTime`

Some invariants express a transition rule of the form "field X cannot change once condition Y holds at wall-clock time". These cannot call `DateHandler.now()` directly inside `verifyInvariants()` — the check would be non-idempotent across TCC merges.

**Pattern:** the setter stamps the mutation time as a persistent field (`lastModifiedTime`). `verifyInvariants()` then compares `this.lastModifiedTime` against the threshold — never calling `DateHandler.now()` inside the predicate.

Three rules apply when using this pattern:
1. **Setters stamp time:** each guarded setter calls `setLastModifiedTime(DateHandler.now())` before modifying the field.
2. **Copy constructor bypasses setters:** assign guarded fields directly so copying an existing aggregate does not stamp a new `lastModifiedTime`. Copy `lastModifiedTime` directly from `other` as well.
3. **`verifyInvariants()` reads the stored time:** the invariant method uses `this.lastModifiedTime`, not `DateHandler.now()`.

```java
private boolean invariantFieldsFinalAfterThreshold() {
    {Aggregate} prev = ({Aggregate}) getPrev();
    if (prev != null && prev.getThresholdDate() != null && this.lastModifiedTime != null
            && this.lastModifiedTime.isAfter(prev.getThresholdDate())) {
        return Objects.equals(this.fieldA, prev.getFieldA())
            && Objects.equals(this.fieldB, prev.getFieldB());
    }
    return true;
}
```

**Cached-snapshot rules:** When the aggregate stores a denormalised copy of an external field (e.g. `externalAggregate.someField`), the predicate reads only the cached value — no cross-aggregate query at check time. This is still P1 because all referenced data lives inside the aggregate.

---

## P2 — Inter-Invariant (Event Subscription)

**Use when:** The rule tracks whether a *referenced external aggregate* has been deleted or updated. The aggregate cannot check this at write time because the external change happens asynchronously.

**Upstream / Downstream:** If aggregate A caches state from aggregate B, then B is upstream of A. `getEventSubscriptions()` always lives in the **downstream (consumer) aggregate**. The upstream (publisher) aggregate must not subscribe to its own events.

The classification consequence is visible in one place — the consumer's `getEventSubscriptions()`,
which is where a P2 classification lands and the publisher has nothing:

```java
// in Shipment (downstream), which caches Warehouse state — never in Warehouse
@Override
public Set<EventSubscription> getEventSubscriptions() {
    Set<EventSubscription> eventSubscriptions = new HashSet<>();
    if (getState() == AggregateState.ACTIVE) {
        for (ShipmentWarehouse warehouse : this.warehouses) {
            eventSubscriptions.add(new ShipmentSubscribesUpdateWarehouse(warehouse));
        }
    }
    return eventSubscriptions;
}
```

That fragment is here to make the direction concrete at classification time, not to be copied:
[`aggregate.md`](aggregate.md) § getEventSubscriptions() Implementation owns the method, including the
`AggregateState.ACTIVE` guard and the one-helper-per-inter-invariant decomposition.

**Implementation:** [`events.md`](events.md) § Canonical Wiring Snippet owns the P2 wiring end to
end — subscription class, single-dispatcher handler, polling bean, EventProcessing and the ByEvent
method. Do not reproduce or vary it here.

---

## P3 — Service Guard

**Use when:** The rule requires a **synchronous check in the service layer** — either:
1. A **global uniqueness constraint** across all instances of an aggregate (own-table read before mutation), or
2. A **DTO field validation** — the saga assembles a DTO from another aggregate in a preceding step and the service method validates a field on that DTO before proceeding.

Both sub-cases execute inside `@Transactional(SERIALIZABLE)` in `*Service.java`, before any aggregate mutation. The data source (own table vs. saga-assembled DTO) does not change the pattern — both are P3.

**When to use P3 vs P2 for uniqueness:**
- Same aggregate's table → P3 (local, transactionally atomic).
- Different aggregate → P2 event cache (eventually consistent); if synchronous enforcement is needed, add a saga data-assembly step to fetch the data as a DTO, then validate it as a P3 check inside the service method.

Placing a uniqueness check at P2 when the authoritative data is local is a mistake: the event cache lags behind reality and allows duplicates in a narrow race window.

**When to choose P4a over P3 for cross-aggregate membership checks:**
If the saga already sends a command to fetch an entity by a compound key (e.g., a slot by warehouseId + shipmentId) and that command throws when the entity doesn't exist, no explicit P3 check is needed — the command failing IS the enforcement (P4a). Always prefer P4a when the saga query can be constructed to fail naturally.

**Implementation recipe — own-table uniqueness:**

```java
public void create{Aggregate}({CreateDto} dto) {
    if ({aggregate}Repository.existsByUniqueFields(dto.getFieldA(), dto.getFieldB())) {
        throw new {App}Exception(DUPLICATE_{AGGREGATE});
    }
    // proceed with command
}
```

**Implementation recipe — DTO field validation (saga-assembled data):**

```java
// The saga fetches {OtherAggregate}Dto in a preceding step, then passes it to this method.
public void create{Aggregate}({CreateDto} dto, {OtherAggregate}Dto otherDto) {
    if (!otherDto.isActive()) {
        throw new {App}Exception(INACTIVE_{OTHER_AGGREGATE}, otherDto.getAggregateId());
    }
    // proceed
}
```

---

---

## P4 — By Construction (Saga-Structural Guarantees)

**Use when:** The rule holds automatically because of how the saga is structured. No P1–P3 enforcement code is added.

**Documentation obligation:** Always add a short comment at the saga step explaining why no explicit check exists, so future readers do not add a redundant guard.

### P4a — Construction Prerequisite

The precondition is **implicit in a saga fetch query**: the command fails (throws) if the precondition is not met, aborting the saga before any mutation.

**When it applies:** The fetch only succeeds when the precondition holds — no separate guard is needed. Prefer P4a over P3 whenever a compound-key command can naturally encode the constraint as a failure.

**Canonical example — membership check:** "the shipment must be registered in the warehouse" is enforced by sending `GetSlotByWarehouseIdAndShipmentIdCommand(warehouseId, shipmentId)`. The `WarehouseService` throws `WAREHOUSE_SLOT_NOT_FOUND` if that shipment is not registered — no explicit P3 check is needed.

```java
// Fetching this DTO enforces the precondition implicitly.
// If the precondition is not met, the command throws and the saga aborts — {RULE_NAME}.
{OtherAggregate}Dto otherDto = commandGateway.send(
    new Get{OtherAggregate}ByConditionCommand(...));
```

### P4b — Construction Invariant

The invariant holds because the saga passes the **same value** to two aggregates in the same workflow. There is no possible inconsistency given a correct saga.

```java
// Both aggregates receive the same sharedId — {RULE_NAME} holds by construction.
commandGateway.send(new Create{AggA}Command(sharedId, ...));
commandGateway.send(new Create{AggB}Command(sharedId, ...));
```

---

## Enforcement Lifecycle

Order in which patterns fire within a single operation:

```
Request arrives
      │
      ▼
[saga data-assembly steps]
    (fetch DTOs from upstream aggregates — P4a/P4b guarantees satisfied here)
      │
      ▼
[P3] Service-layer guard
    (in *Service.java — own-table reads / uniqueness, or DTO field validation from saga step;
     runs inside @Transactional(SERIALIZABLE), before any aggregate mutation)
      │
      ▼
[P1] Intra-invariant check
    (verifyInvariants() at UoW commit)
      │
      ▼
    commit
      │
      ▼  (async, ~1 s poll interval)
[P2] Inter-invariant event handler
    (consumer caches publisher state update)
```

P3 and P1 are synchronous and strongly consistent. P2 is asynchronous and eventually consistent.
