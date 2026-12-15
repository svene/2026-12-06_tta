# Virtual threads with Quarkus

How the [virtual-threads Technique](README.md) is realised with Quarkus and Maven. The examples come from the supermarket demo (Quarkus 3.33, Java 25), which made the switch on 2026-10-06.

## How Quarkus decides the thread

Quarkus picks the execution model **per method, from its signature and annotations**:

| Method | Runs on | Blocking allowed? |
|---|---|---|
| returns `Uni`/`Multi` (or `CompletionStage`) | Vert.x event loop (platform thread) | **no**: blocking there stalls every request served by that loop; Quarkus throws `BlockingOperationNotAllowedException` for known blocking APIs |
| returns a plain type, or `@Blocking` | worker pool (platform threads) | yes, but each wait holds a platform thread |
| `@RunOnVirtualThread` | a new virtual thread | **yes, and it doesn't hold a platform thread** |

This works the same way for REST endpoints, `@Incoming` Kafka methods, `@Scheduled` methods, gRPC and others. So a REST Receiver with a plain return type runs on a platform worker thread unless it carries `@RunOnVirtualThread`; that is why the [architecture test](#enforcement) requires the annotation.

**On the class, the annotation doesn't count everywhere** (read in the deployment sources of Quarkus 3.33.2 and 3.40.1, which agree):

| Entry point | `@RunOnVirtualThread` on the class |
|---|---|
| REST endpoint | counts; an annotation on the method is looked up first. With a Contract interface that carries the JAX-RS annotations, it counts on the implementing Receiver |
| `@Incoming` | counts only for methods that also carry `@Blocking` or `@Transactional`; otherwise it is ignored, and the method runs on a platform worker thread by default (on the event loop, if the channel is in-memory instead of Kafka) |
| `@Scheduled` | ignored; only the method is looked at |

So `@Incoming` and `@Scheduled` methods carry it themselves.

## What runs where

What each kind of entry point runs on once the Technique is applied:

| Part | Runs on | How |
|---|---|---|
| REST Receivers | virtual thread | `@RunOnVirtualThread` on the class |
| Kafka Receivers (`@Incoming`) | virtual thread, one message at a time per channel | `@RunOnVirtualThread` on the method instead of `@Blocking`, plus the [concurrency cap](#kafka) |
| `@Scheduled` methods | virtual thread | `@RunOnVirtualThread` on the method |
| async event observers | virtual thread, one per event | core fires through `AsyncEvents` on the `@EventExecutor` ([Async events](#async-events)) |
| one-off work at startup | virtual thread | a Vert.x timer hands it to the `@VirtualThreads` executor ([Startup work](#startup-work)) |
| SSE streams | event loop | stay `Multi`: a stream holds no thread while idle |
| a Kafka failure handler | event loop | stays: SmallRye's `KafkaFailureHandler` interface returns `Uni` |
| delayed work on a timer | Quarkus' worker pool, timer | stays: holds no thread while waiting |
| SOAP endpoints (quarkus-cxf) | CXF worker thread | stays: quarkus-cxf 3.33 can't run service endpoints on virtual threads; keep them non-blocking |

So Mutiny remains only where an interface or a stream requires it. The supermarket demo keeps its own table, class by class: [What runs where in the demo @0dd2054](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/0dd2054/docs/architecture/virtual-threads-in-this-project.md#what-runs-where).

## Kafka

```properties
# The receivers run on virtual threads (@RunOnVirtualThread). SmallRye would then process
# a channel's messages concurrently and out of order (default up to 1024 at once); 1 keeps
# them one at a time, in order, so the fail-stop above holds. Applies to each method on its own.
smallrye.messaging.worker.<virtual-thread>.max-concurrency=1
```

`<virtual-thread>` is written literally. The cap applies to each `@Incoming` method on its own; a named worker is the alternative. The fail-stop is `DeadLetterOrFailStop` ([Kafka with Quarkus: DLQ mechanics](../../technologies/kafka/quarkus.md#the-dlq-mechanics)).

## Async events

Core (`cross/events`):

```java
/** Names the executor core's async events are delivered on. */
@Qualifier @Retention(RUNTIME) @Target({FIELD, METHOD, PARAMETER})
public @interface EventExecutor {}

/**
 * Fires core's events to their async observers on the EventExecutor, instead of CDI's default executor
 * (Quarkus' platform worker pool). The observers of one event are still notified one after another, in one task.
 */
@ApplicationScoped
public class AsyncEvents {
    @Inject Event<InventoryEvent> inventoryEvents;
    @Inject Event<OccupancyChanged> occupancyEvents;
    @Inject @EventExecutor Executor executor;

    public void fire(InventoryEvent event) {
        inventoryEvents.fireAsync(event, NotificationOptions.ofExecutor(executor));
    }

    public void fire(OccupancyChanged event) {
        occupancyEvents.fireAsync(event, NotificationOptions.ofExecutor(executor));
    }
}
```

Handlers inject `AsyncEvents` instead of `Event<…>`. `inbound-event` produces the executor:

```java
@ApplicationScoped
public class EventExecutorProducer {
    @Produces @EventExecutor
    Executor eventExecutor(@VirtualThreads ExecutorService virtualThreads) {
        return virtualThreads;
    }
}
```

`@VirtualThreads ExecutorService` is Quarkus' managed virtual-thread executor. Core sees only `java.util.concurrent.Executor` and its own qualifier, so it stays free of threading technology.

## Startup work

A `StartupEvent` observer runs on the main thread, and a Vert.x timer callback on the event loop. Startup work that blocks is handed to the virtual-thread executor:

```java
@Inject @VirtualThreads ExecutorService virtualThreads;

/** A one-off timer; the seed blocks (JDBC, supplier calls), so it runs on a virtual thread, not the event loop. */
void onStart(@Observes StartupEvent event) {
    if (!enabled.get()) return;
    vertx.setTimer(startupDelay.toMillis(), id -> virtualThreads.execute(this::seed));
}
```

## Enforcement

In `ArchitectureTest` (ArchUnit). The annotations are matched by name, `RUN_ON_VIRTUAL_THREAD = "io.smallrye.common.annotation.RunOnVirtualThread"`, because the scan doesn't open third-party JARs.

```java
private static final List<String> REST_ANNOTATIONS = List.of(
    "jakarta.ws.rs.GET", "jakarta.ws.rs.POST", "jakarta.ws.rs.PUT", "jakarta.ws.rs.DELETE", "jakarta.ws.rs.PATCH");
/** What makes a method a Kafka or scheduler entry point; the last two hold a repeated annotation. */
private static final List<String> MESSAGE_AND_TIMER_ANNOTATIONS = List.of(
    "org.eclipse.microprofile.reactive.messaging.Incoming", "io.quarkus.scheduler.Scheduled",
    "io.smallrye.reactive.messaging.annotations.Incomings", "io.quarkus.scheduler.Scheduled$Schedules");
private static final List<String> STREAM_TYPES = List.of("io.smallrye.mutiny.Uni", "io.smallrye.mutiny.Multi");

/** On the class, @RunOnVirtualThread counts for REST only. */
@Test
void entry_points_run_on_virtual_threads() {
    String reason = "a blocking entry point must not hold a platform thread while it waits";
    methods().that(areBlockingEntryPoints("REST", REST_ANNOTATIONS))
        .should().beAnnotatedWith(RUN_ON_VIRTUAL_THREAD)
        .orShould().beDeclaredInClassesThat().areAnnotatedWith(RUN_ON_VIRTUAL_THREAD)
        .because(reason)
        .check(importedClasses);
    methods().that(areBlockingEntryPoints("Kafka or scheduler", MESSAGE_AND_TIMER_ANNOTATIONS))
        .should().beAnnotatedWith(RUN_ON_VIRTUAL_THREAD)
        .because(reason)
        .allowEmptyShould(true)
        .check(importedClasses);
}

/** A method that has one of the annotations, or whose declaration in an implemented interface has. */
private static DescribedPredicate<JavaMethod> areBlockingEntryPoints(String kind, List<String> annotations) {
    return DescribedPredicate.describe("are " + kind + " entry points not returning Uni or Multi",
        method -> !method.getOwner().isInterface()
            && !STREAM_TYPES.contains(method.getRawReturnType().getName())
            && Stream.concat(Stream.of(method), declarationsInInterfaces(method))
                .anyMatch(declaration -> annotations.stream().anyMatch(declaration::isAnnotatedWith)));
}

private static Stream<JavaMethod> declarationsInInterfaces(JavaMethod method) {
    String[] parameterTypes = method.getRawParameterTypes().stream().map(JavaClass::getName).toArray(String[]::new);
    return method.getOwner().getAllRawInterfaces().stream()
        .flatMap(type -> type.tryGetMethod(method.getName(), parameterTypes).stream());
}

/** @Blocking means a platform worker thread; @RunOnVirtualThread replaces it. */
@Test
void nothing_runs_on_platform_worker_threads() {
    noMethods()
        .should().beAnnotatedWith("io.smallrye.reactive.messaging.annotations.Blocking")
        .orShould().beAnnotatedWith("io.smallrye.common.annotation.Blocking")
        .orShould().beDeclaredInClassesThat().areAnnotatedWith("io.smallrye.common.annotation.Blocking")
        .because("blocking code runs on virtual threads (@RunOnVirtualThread)")
        .check(importedClasses);
}

/**
 * Core fires its async events only through AsyncEvents: a direct Event.fireAsync(event) would
 * deliver them on CDI's default executor, a platform worker thread, where the observers would block it.
 */
@Test
void async_events_are_fired_only_through_async_events() {
    noClasses().that().doNotHaveSimpleName("AsyncEvents")
        .should().callMethodWhere(DescribedPredicate.describe(
            "Event.fireAsync",
            call -> call.getTargetOwner().getName().equals("jakarta.enterprise.event.Event")
                && call.getName().equals("fireAsync")))
        .because("AsyncEvents delivers them on the @EventExecutor (virtual threads)")
        .check(importedClasses);
}
```

Without the annotation, Quarkus would silently fall back to a platform thread. What the first rule takes into account:

- **Method or class.** REST accepts the annotation on either; Kafka and the scheduler only on the method, because Quarkus [ignores it on the class](#how-quarkus-decides-the-thread).
- **Interfaces are exempt**: REST clients carry `@POST` too, but are outbound.
- **Contracts.** A REST Receiver that implements a generated Contract ([OpenAPI](../openapi/README.md)) has `@GET` and the like only on the interface method. So a method is also an entry point when the same method, by name and raw parameter types, has the annotation in an implemented interface. The Contract must be part of the scan.
- **Repeated annotations.** Several `@Incoming` or `@Scheduled` on one method compile to a container annotation, `Incomings` or `Scheduled$Schedules`, so the rule lists these too.
- **No Kafka, no timers.** `allowEmptyShould(true)` keeps the second half green in a project without such methods; ArchUnit fails a rule that matches nothing by default.

The second rule also looks at `@Blocking` on the class: on a REST Receiver it moves a method returning `Uni` to a worker thread, and the first rule skips those.

This version of the two rules comes from the tta Scaffolder 1.1.0 ([below](#the-tta-scaffolder)). The demo's own (@07dadee) is older: one rule for all entry points, which accepts the annotation on the class everywhere and doesn't look at Contracts, containers or `@Blocking` on a class. The demo's code is not affected: its `@Incoming` and `@Scheduled` methods all carry the annotation themselves.

## Testing

**One message at a time, in order** (`KafkaTransientFailureTest`). Each delivery is slowed down, so an overlap would show. Verified to fail without the concurrency cap.

```java
@Test
void messages_are_processed_one_at_a_time_in_order() throws Exception {
    var processed = new CopyOnWriteArrayList<Integer>();
    var inFlight = new AtomicInteger();
    var maxInFlight = new AtomicInteger();
    doAnswer(invocation -> {
        maxInFlight.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
        try {
            Thread.sleep(50);
            processed.add(invocation.getArgument(2));
            return invocation.callRealMethod();
        } finally {
            inFlight.decrementAndGet();
        }
    }).when(supplierOrderService).receiveDelivery(anyString(), eq(ProductType.FRUIT), anyInt());

    for (int quantity = 1; quantity <= 10; quantity++) {
        send("transient-fruit-deliveries", """
            {"productName": "Mango", "quantity": %d}""".formatted(quantity));
    }

    await().atMost(15, SECONDS).untilAsserted(() -> assertThat(processed).hasSize(10));
    assertThat(processed).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
    assertThat(maxInFlight).hasValue(1);
}
```

**Observers on a virtual thread** (`AsyncEventsTest`), with a recorder in the test sources:

```java
/** @Singleton: no client proxy, so the test reads the real field. */
@Singleton
public class TestEventThreadRecorder {
    final Queue<Thread> threads = new ConcurrentLinkedQueue<>();

    void onSupplierOrdersChanged(@ObservesAsync SupplierOrdersChanged event) {
        threads.add(Thread.currentThread());
    }
}

@QuarkusTest
class AsyncEventsTest {
    @Inject AsyncEvents asyncEvents;
    @Inject TestEventThreadRecorder recorder;

    @Test
    void observers_run_on_a_virtual_thread() {
        recorder.threads.clear();
        asyncEvents.fire(new SupplierOrdersChanged());
        await().atMost(5, SECONDS).untilAsserted(() -> assertThat(recorder.threads).isNotEmpty());
        assertThat(recorder.threads).allSatisfy(thread -> assertThat(thread.isVirtual()).isTrue());
    }
}
```

### The pinning check

Run the full `app-server` suite once with JFR, with the threshold at 0 ms:

```bash
mvn test -pl app-server "-DargLine=-XX:StartFlightRecording=filename=/tmp/pin.jfr,dumponexit=true,jdk.VirtualThreadPinned#enabled=true,jdk.VirtualThreadPinned#threshold=0ms,jdk.VirtualThreadPinned#stackTrace=true"
jfr print --events jdk.VirtualThreadPinned /tmp/pin.jfr
```

In the demo (2026-10-06) the recording had about 1,700 events from virtual threads and **no pinning events**. The old `-Djdk.tracePinnedThreads` flag is gone since Java 24. Virtual threads are not in a classic `jstack` dump; use `jcmd <pid> Thread.dump_to_file -format=json <file>`.

The switch also exposed a race in the demo's fail-stop test, which the same change fixed.

## Versions and limits

- **Java 25.** Quarkus 3.33 can't read Java 27 bytecode ("Unsupported class file major version 71"), so the demo targets Java 25 (`maven.compiler.release` 25, `.sdkmanrc`). Running on a Java 27 JDK with target 25 works.
- **Pools.** HTTP requests no longer queue for a worker thread; the database connection pool (Agroal, default 20 connections) is now what limits concurrent database work. That's irrelevant at demo load.
- **SOAP.** quarkus-cxf 3.33 has no `@RunOnVirtualThread` for SOAP service endpoints.
- **Waiting for a `Uni`.** On a virtual thread, Mutiny's `...AndAwait()` methods and `uni.await().atMost(...)` don't pin the carrier; Quarkus supports this ([Migrating from Mutiny](migrating-from-mutiny.md)).

## The tta Scaffolder

Since 1.1.0 ([scaffolder#34](https://github.com/svene/2026-11-29_tta-scaffolder/issues/34), [PR 41](https://github.com/svene/2026-11-29_tta-scaffolder/pull/41)) every generated project follows this Technique; there is no option to turn it off.

- **REST Receivers** carry `@RunOnVirtualThread` on the class, **Kafka Receivers** on the `@Incoming` method. So does the `@Scheduled` method of `JsBundleWatcher` (htmx-hono, dev mode).
- **Kafka** has the [concurrency cap](#kafka), and `OrderMessageReceiverTest.messages_are_processed_one_at_a_time_in_order` checks it.
- **The two thread rules** of the [Enforcement](#enforcement) section are in the generated `ArchitectureTest`. The third, about `AsyncEvents`, is not: generated code fires no async CDI events yet.

Up to 1.0.0 the Kafka Receivers carried `@Blocking` (platform worker threads, one message at a time), and `KafkaConventionsTest.retried_consumers_are_blocking` required it; 1.1.0 removed that rule. What stood in the way was Java 21, which rule 8 excludes; 1.0.0 dropped it.

PR 41 reports:

- **Order.** Ten messages with a Handler that sleeps 50 ms: without `max-concurrency=1` the ordering test fails; with it, order is kept and at most one message is in flight.
- **Pinning.** The [check](#the-pinning-check) over the `app-server` tests of a `kafka` + `htmx-hono` project, with and without `openapi`, on Java 25: no events. A control program that pins on purpose gave one with the same settings, so the recording does see pinning.

## Sources

See the [Technique](README.md#sources). Files in the supermarket demo @07dadee: [virtual-threads-in-this-project.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/virtual-threads-in-this-project.md), [ArchitectureTest](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/app-server/src/test/java/org/svenehrke/triptychdemo/devsupport/ArchitectureTest.java), [AsyncEvents](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/core/src/main/java/org/svenehrke/triptychdemo/cross/events/AsyncEvents.java), [EventExecutorProducer](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/inbound-event/src/main/java/org/svenehrke/triptychdemo/cross/events/EventExecutorProducer.java), [AsyncEventsTest](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/app-server/src/test/java/org/svenehrke/triptychdemo/server/AsyncEventsTest.java), [application.properties](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/app-server/src/main/resources/application.properties).

Where the annotation counts, in Quarkus 3.40.1 (the decisive code is the same in 3.33.2): [EndpointIndexer](https://github.com/quarkusio/quarkus/blob/3.40.1/independent-projects/resteasy-reactive/common/processor/src/main/java/org/jboss/resteasy/reactive/common/processor/EndpointIndexer.java) (REST), [QuarkusMediatorConfigurationUtil](https://github.com/quarkusio/quarkus/blob/3.40.1/extensions/smallrye-reactive-messaging/deployment/src/main/java/io/quarkus/smallrye/reactivemessaging/deployment/QuarkusMediatorConfigurationUtil.java) (`@Incoming`), [SchedulerProcessor](https://github.com/quarkusio/quarkus/blob/3.40.1/extensions/scheduler/deployment/src/main/java/io/quarkus/scheduler/deployment/SchedulerProcessor.java) (`@Scheduled`). The two thread rules: the Scaffolder's generated [ArchitectureTest @v1.1.0](https://github.com/svene/2026-11-29_tta-scaffolder/blob/v1.1.0/src/test/resources/golden/kafka/app-server/src/test/java/org/acme/shop/devsupport/ArchitectureTest.java); its evidence: [PR 41](https://github.com/svene/2026-11-29_tta-scaffolder/pull/41).
