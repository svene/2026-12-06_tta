# Virtual threads

Request/response code is plain blocking code that runs on a virtual thread. A stream library is used only where data really flows as a stream, or where a framework interface demands it. [Virtual threads with Quarkus](quarkus.md) shows how Quarkus and Maven realise it. [Migrating from Mutiny](migrating-from-mutiny.md) moves a code base that is reactive everywhere. [Fan-out with structured concurrency](structured-concurrency.md) covers parallel calls inside one request.

## What it is

Reactive libraries (Mutiny with its `Uni`/`Multi`, RxJava, Reactor) solve two different problems. Virtual threads replace only the first.

### 1. Waiting without holding a thread

A platform thread that waits for a database or an HTTP call is blocked, and platform threads are expensive: about 1 MB of stack each, and a pool has a few hundred at most. A service with many concurrent slow calls runs out of threads long before it runs out of CPU. The reactive answer: a call returns a `Uni` right away, the thread does other work, and a callback continues once the result arrives. Few threads (the Vert.x event loop) serve many requests. Mutiny was created for Quarkus in 2019, years before virtual threads became final in Java 21.

The price is paid in every line of code:

```java
// reactive: every step that waits is a callback
public Uni<Response> checkout(Order order) {
    return inventory.lockRows(order)
        .onItem().transformToUni(rows -> rows.sufficient(order)
            ? inventory.decrement(order).replaceWith(Response.ok().build())
            : Uni.createFrom().item(Response.status(409).build()))
        .onFailure().retry().atMost(3);
}
```

**Virtual threads solve the same problem in the JVM instead of in your code.** A virtual thread that blocks is unmounted from its carrier (platform) thread. The carrier then runs another virtual thread, and the waiting one continues when its I/O completes. Virtual threads are cheap enough to create one per request or message. So you write the sequential version and still don't hold a platform thread while waiting:

```java
// blocking code on a virtual thread: same efficiency while waiting
@RunOnVirtualThread
public Response checkout(Order order) {
    var rows = inventory.lockRows(order);
    if (!rows.sufficient(order)) return Response.status(409).build();
    inventory.decrement(order);
    return Response.ok().build();
}
```

### 2. Composing streams of events over time

Some data is a stream by nature: inventory changes pushed to browsers, Kafka records, ticks of a timer. Merging sources, mapping, buffering, back-pressure, and cleaning up when a subscriber disconnects are stream operations. That is not a threading problem, so virtual threads don't help. Without a stream library you write the queues, timers and cancellation by hand. Mutiny's `Multi` (a relative of RxJava and RxJS) is the right tool here:

```java
return Multi.createBy().merging().streams(
    Multi.createFrom().publisher(inventoryEvents),
    Multi.createFrom().ticks().every(Duration.ofSeconds(15)).map(tick -> heartbeat));
```

### For frontend developers

| Java / Quarkus | JavaScript / Angular |
|---|---|
| `Uni` chains (`.onItem().transformToUni(...)`) | Promise chains (`.then(...).then(...)`) |
| blocking code on virtual threads | `async`/`await` (sequential-looking code, the runtime suspends it) |
| `Multi` | RxJS `Observable` |

JavaScript went from callbacks to Promise chains to `async/await`. Java has gone from blocking threads to reactive chains to virtual threads. Angular is also moving from "RxJS for everything" to Signals for state, with RxJS kept for real event streams. The direction is the same: the general reactive library is kept for the job it is best at, composing streams.

## Where it sits in TTA

```mermaid
flowchart LR
  subgraph inbound[inbound]
    R["Receivers<br/>(HTTP, Kafka, scheduler,<br/>event observers)"]
  end
  subgraph core[core]
    H[Handlers] --> E["names an Executor<br/>for its async events"]
  end
  subgraph outbound[outbound]
    S["Services<br/>(blocking clients)"]
  end
  R -- "runs on a virtual thread" --> H
  H --> S
  E -. "produced by an inbound module<br/>as a virtual-thread executor" .-> R
```

- **Inbound.** Each [Receiver](../../../GLOSSARY.md#roles) entry point decides the thread its code runs on. A blocking entry point runs on a virtual thread. A streaming one (a server-sent events endpoint) stays a stream and holds no thread while idle.
- **Core.** [Handlers](../../../GLOSSARY.md#roles) and [SPIs](../../../GLOSSARY.md#roles) take and return plain types, never `Uni`/`Multi`. Core knows no threading technology. Where core fires asynchronous events, it names the executor they are delivered on and sees only a plain `Executor`; an inbound module produces it.
- **Outbound.** [Services](../../../GLOSSARY.md#roles) use blocking clients (JDBC, a blocking REST client, the Kafka producer). They run on the caller's virtual thread.

## Rules

1. **Blocking entry points run on a virtual thread.** Every HTTP, messaging and scheduler entry point that does I/O, and the delivery of in-process async events, runs on a virtual thread. Without an explicit marker, a framework may silently fall back to a platform thread.
2. **No platform worker threads for blocking code.** A worker pool would hold one platform thread per wait.
3. **Streams stay streams.** Server-sent events, WebSocket streams, stream processing and merging event sources use the stream library. So does code that implements a framework interface declaring `Uni`/`Multi`. Parallel calls inside one request may stay `Uni.combine()` for now, awaited on the virtual thread, until structured concurrency is final ([Fan-out](structured-concurrency.md)).
4. **Core stays free of threading.** Handlers and SPIs return plain types. Core names the executor of its async events by a qualifier; an inbound module produces it as a virtual-thread executor.
5. **Ordered consumers process one message at a time.** On virtual threads a messaging framework may process a channel's messages concurrently and out of order. If order, or a stop-on-failure strategy, matters, cap the concurrency at 1. See [Kafka](#kafka-one-message-at-a-time).
6. **Async events are fired on the event executor, not handed off per observer.** See [Async events](#async-events-on-the-executor-not-per-observer).
7. **CPU-bound work runs on a bounded platform pool.** Virtual threads help with waiting, not with computing.
8. **Java 24 or later.** Up to Java 23, a virtual thread that blocks inside a `synchronized` block pins its carrier thread: the platform thread stays blocked, which defeats the purpose and can deadlock under load. JEP 491 (Java 24) removed that. Many libraries (JDBC drivers, Kafka clients, Jackson, logging) use `synchronized` internally.

| Code | Model |
|---|---|
| HTTP endpoint / gRPC method doing I/O | blocking, on a virtual thread |
| Kafka consumer, order irrelevant | blocking, on a virtual thread |
| Kafka consumer, order or fail-stop matters | blocking, on a virtual thread with max concurrency 1 (or a platform worker thread, where rule 2 is not adopted) |
| scheduled job | blocking, on a virtual thread |
| SSE, WebSocket streams, merging event sources | `Multi` |
| parallel calls inside one request | Java 25: `Uni.combine()` awaited on the virtual thread, or a virtual-thread executor; once final: `StructuredTaskScope` ([Fan-out](structured-concurrency.md)) |
| CPU-heavy work | bounded platform pool |
| truly high fan-in event-loop code, where even a virtual thread per event is too much | event loop (rare in business systems) |

### Kafka: one message at a time

On a virtual thread, SmallRye processes a channel's messages **concurrently and out of order**, up to 1024 at once by default. A spike in the demo showed it: 10 messages all started before the first finished, and they finished in random order. A Receiver that relies on one-at-a-time processing breaks: a fail-stop strategy stops a channel after a persistent failure (see [Kafka: Trade-offs](../../technologies/kafka/README.md#trade-offs)), and the messages behind it must not be processed in the meantime. Capping the concurrency at 1 restores it: the messages run one at a time, in order, each on a virtual thread.

### Async events: on the executor, not per observer

Core fires in-process events to async observers. In CDI the default executor is, in Quarkus, the platform worker pool. ArC notifies the async observers of one event **one after another in a single task**. If each observer handed its work to a virtual thread of its own, the observers would run in parallel; in the demo, the four observers of one event (DC seed, auto-purchasing, auto-replenishment, shipment catch-up) could have ordered the same product from a supplier twice.

So the executor is changed where the event is fired, not in the observers. Core fires through one class that passes the executor; core names that executor by a qualifier and sees a plain `java.util.concurrent.Executor`; an inbound module produces it as a virtual-thread executor. The observers of one event still run one after another, on one virtual thread per event. Code: [Virtual threads with Quarkus: Async events](quarkus.md#async-events).

### What enforces them

| Rule | Check |
|---|---|
| 1. blocking entry points on a virtual thread | architecture test |
| 2. no platform worker threads | architecture test |
| 4. core fires async events only through the one class | architecture test |
| 5. one message at a time | an integration test that fails without the cap |
| 6. observers run on a virtual thread | an integration test |
| 3, 4 (plain types), 7 | review |
| no pinning | a JFR recording, once ([Pinning check](quarkus.md#the-pinning-check)) |

## Applying it to a new feature

1. **Each new Receiver entry point** that blocks gets the virtual-thread marker, where the framework honours it: not every kind of entry point takes it from the class ([with Quarkus](quarkus.md#how-quarkus-decides-the-thread)). A streaming entry point returns a stream instead.
2. **A new Kafka Receiver** inherits the concurrency cap if it is set globally; check that it is.
3. **A new async event** is fired through core's event class, never directly.
4. **New Handlers, SPIs and Services** take and return plain types.

The architecture test fails the build if step 1 or 3 is missed.

## Testing

- **Thread type.** A test observer records `Thread.currentThread()` and asserts `isVirtual()`.
- **Ordering.** Send several messages, slow each one down, and assert that they were processed in order and never more than one at a time. Verify that the test fails without the cap.
- **Pinning.** Run the suite once with JFR and look for `jdk.VirtualThreadPinned` events. Repeat after a library upgrade.
- **Races.** Different thread scheduling can expose races in existing tests, for example a test that reacts to a log entry written just *before* the step it wants to wait for. Treat a new flaky test as a hint, not as noise. The demo's switch exposed one in its fail-stop test.

## Trade-offs

**What gets simpler**, for a code base that used Mutiny everywhere:

- **Control flow is plain Java again:** `if`, `for`, `try/catch/finally` and early `return` instead of `transformToUni`, `onFailure().recoverWithItem`, `Multi.createFrom().iterable(...).onItem().transformToUniAndConcatenate`.
- **Transactions:** `@Transactional` with Hibernate ORM / Panache instead of `Panache.withTransaction(...)`, reactive sessions, and keeping track of which session belongs to which Vert.x context.
- **Stack traces and debugging:** one readable stack per request, breakpoints that stop where you expect. Reactive stack traces mostly show the operator machinery.
- **Context:** `ThreadLocal`, MDC logging, security context and OpenTelemetry spans just work. With reactive code they depend on context propagation across callbacks.
- **Error handling:** an exception propagates like an exception. With reactive code, a forgotten `subscribe` or a failure swallowed in a chain fails silently.
- **Tests:** call the method and assert. No `.await().indefinitely()` and no `UniAssertSubscriber`.
- **Onboarding:** new team members need Java, not a reactive operator vocabulary. Code review also gets easier: "does this lambda run now or later?" stops being a question.

What doesn't change: the domain logic, the APIs of the endpoints and topics, and the fault tolerance annotations (`@Retry`, `@Timeout`, `@CircuitBreaker` work on blocking methods).

**What it costs:**

- **The limit moves to the resource pools.** Requests no longer queue for a worker thread, so a burst goes straight to the database connection pool (Agroal: 20 connections by default) and to downstream services. Size the pools deliberately, and use a semaphore or a rate limiter where a downstream service needs protection.
- **Ordered consumers need the cap**, and with it, a channel processes no faster than on a platform worker thread.
- **Thread-local caches:** libraries that cache expensive objects per thread (assuming a few long-lived pooled threads) create one per virtual thread instead. Watch the memory and allocation profile after the switch.
- **Remaining pinning:** native frames (JNI) and class initialisation can still pin. The JFR event `jdk.VirtualThreadPinned` shows where.
- **Not every extension supports it.** Check each inbound Technology; an endpoint that doesn't block can stay where it is.
- **Code that never was reactive gets no simpler.** It only stops holding platform threads.

### How it got here

The supermarket demo never went reactive: its Handlers, SPIs and Services returned plain types, persistence was plain JDBC and classic MongoDB Panache, and supplier calls used the REST client and CXF. Its programming model already was the modern one; what was missing was the execution side. The blocking code ran on platform worker threads (`@Blocking` Kafka Receivers, REST Receivers with plain return types), so every wait held one.

A first analysis (2026-10-06) recommended no change: virtual threads would simplify nothing, and on Kafka they would lose ordering and fail-stop. The direction was then set the other way: the demo must follow the modern Quarkus model, with no blocked platform threads even in a demo. The concurrency cap answered the Kafka objection. The change kept every library and made the code no simpler, but it stopped blocking platform threads.

The approved plan put the virtual-thread hand-off in each async observer and rejected passing an executor in core as "a threading concern in core". The implementation did the reverse, for the ordering reason in [Async events](#async-events-on-the-executor-not-per-observer); core only names the executor by a qualifier, so it stays free of threading technology.

Up to 1.0.0 the tta Scaffolder does not adopt this Technique: its Kafka Receivers use `@Blocking` ([Kafka with Quarkus: DLQ mechanics](../../technologies/kafka/quarkus.md#the-dlq-mechanics)). The adoption is under way ([The tta Scaffolder](quarkus.md#the-tta-scaffolder)).

## Sources

- The supermarket demo @07dadee: [virtual-threads-vs-mutiny.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/virtual-threads-vs-mutiny.md), [virtual-threads-in-this-project.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/virtual-threads-in-this-project.md), [virtual-threads-migrating-from-mutiny.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/virtual-threads-migrating-from-mutiny.md), all written 2026-10-06 against Quarkus 3.33 and Java 25.
- [Quarkus: Virtual thread support reference](https://quarkus.io/guides/virtual-threads)
- [Quarkus: Virtual Thread support with Reactive Messaging](https://quarkus.io/version/3.33/guides/messaging-virtual-threads)
- [Quarkus blog: Processing Kafka records on virtual threads](https://quarkus.io/blog/virtual-threads-4/)
- [JEP 444: Virtual Threads](https://openjdk.org/jeps/444)
- [JEP 491: Synchronize Virtual Threads without Pinning](https://openjdk.org/jeps/491)
- Structured concurrency and Mutiny's combining: see [Fan-out: Sources](structured-concurrency.md#sources)
