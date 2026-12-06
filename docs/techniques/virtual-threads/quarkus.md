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

## What runs where

What each kind of entry point runs on once the Technique is applied:

| Part | Runs on | How |
|---|---|---|
| REST Receivers | virtual thread | `@RunOnVirtualThread` on the class |
| Kafka Receivers (`@Incoming`) | virtual thread, one message at a time per channel | `@RunOnVirtualThread` instead of `@Blocking`, plus the [concurrency cap](#kafka) |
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
@Test
void entry_points_run_on_virtual_threads() {
    List<String> entryPointAnnotations = List.of(
        "jakarta.ws.rs.GET", "jakarta.ws.rs.POST", "jakarta.ws.rs.PUT", "jakarta.ws.rs.DELETE", "jakarta.ws.rs.PATCH",
        "org.eclipse.microprofile.reactive.messaging.Incoming", "io.quarkus.scheduler.Scheduled");
    List<String> streamTypes = List.of("io.smallrye.mutiny.Uni", "io.smallrye.mutiny.Multi");
    DescribedPredicate<JavaMethod> blockingEntryPoint = DescribedPredicate.describe(
        "are REST, Kafka or scheduler entry points not returning Uni/Multi",
        method -> !method.getOwner().isInterface()
            && entryPointAnnotations.stream().anyMatch(method::isAnnotatedWith)
            && !streamTypes.contains(method.getRawReturnType().getName())
    );
    methods().that(blockingEntryPoint)
        .should().beAnnotatedWith(RUN_ON_VIRTUAL_THREAD)
        .orShould().beDeclaredInClassesThat().areAnnotatedWith(RUN_ON_VIRTUAL_THREAD)
        .because("a blocking entry point must not hold a platform thread while it waits")
        .check(importedClasses);
}

/** @Blocking means a platform worker thread; @RunOnVirtualThread replaces it. */
@Test
void nothing_runs_on_platform_worker_threads() {
    noMethods()
        .should().beAnnotatedWith("io.smallrye.reactive.messaging.annotations.Blocking")
        .orShould().beAnnotatedWith("io.smallrye.common.annotation.Blocking")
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

Interfaces are exempt from the first rule: REST clients carry `@POST` too, but are outbound. Without the annotation, Quarkus would silently fall back to a platform thread.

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

The Scaffolder does not adopt this Technique. Its Kafka Receivers carry `@Blocking` (platform worker threads, one message at a time), and its `KafkaConventionsTest.retried_consumers_are_blocking` requires it ([Kafka with Quarkus](../../technologies/kafka/quarkus.md)). Releases after 0.7.0 say so in the generated `docs/kafka-messaging.md`. Adopting it would cover every entry point, not only Kafka (rule 1), and rule 8 needs Java 24+, while the Scaffolder also offers Java 21. So adopting it means a Java-25-only Choice or dropping Java 21.

## Sources

See the [Technique](README.md#sources). Files in the supermarket demo @07dadee: [virtual-threads-in-this-project.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/virtual-threads-in-this-project.md), [ArchitectureTest](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/app-server/src/test/java/org/svenehrke/triptychdemo/devsupport/ArchitectureTest.java), [AsyncEvents](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/core/src/main/java/org/svenehrke/triptychdemo/cross/events/AsyncEvents.java), [EventExecutorProducer](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/inbound-event/src/main/java/org/svenehrke/triptychdemo/cross/events/EventExecutorProducer.java), [AsyncEventsTest](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/app-server/src/test/java/org/svenehrke/triptychdemo/server/AsyncEventsTest.java), [application.properties](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/app-server/src/main/resources/application.properties).
