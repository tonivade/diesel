# Diesel

[![Sonatype Central](https://maven-badges.sml.io/sonatype-central/com.github.tonivade/diesel/badge.svg)](https://maven-badges.sml.io/sonatype-central/com.github.tonivade/diesel/)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

**Diesel** is a Java library for describing effectful programs, composing them sequentially or concurrently, and generating type-safe domain-specific language (DSL) APIs with an annotation processor.

A `Program<S, E, T>` describes a computation that uses a context of type `S`, can fail with an error of type `E`, and produces a value of type `T`. Programs are declarative: building a program does not run its effects. Evaluation starts only when you call `eval(...)` or another evaluation method.

## What's new in 0.18

Diesel 0.18 adds virtual time for tests, in a new `diesel-test` artifact, builds the context of an application with resources, like the layers of other effect systems, and publishes its artifacts as Java modules.

- **Virtual time (new artifact):** `TestClock`, in `com.github.tonivade:diesel-test`, evaluates programs with a clock that moves without waiting, so the delays of `sleep`, `timeout`, `retry`, and `repeat` take no real time, and `timed` measures virtual time. `run` moves the clock until the program ends, and `advance` moves it step by step. See [Testing with virtual time](#testing-with-virtual-time).
- **Layers with `Resource`:** `andThen` acquires a resource with the value of another one as its context, and `local` and `provide` adapt or fix the context of a resource. `Combine.zip` and `Concurrent.parZip` combine from 2 to 9 resources, acquired one after the other or in parallel. See [Layers](#layers-building-the-context-with-resources).
- **Shared resources:** `memoize()` acquires a resource lazily, at most once, the first time it's used, and releases it with the outer resource.
- **Java modules:** the three artifacts are now modules: `com.github.tonivade.diesel`, `com.github.tonivade.diesel.processor`, and `com.github.tonivade.diesel.test`. They still work on the classpath.
- **New example:** [`Game.java`](examples/Game.java), a game whose context is built with resources.

**Upgrading from 0.17:**

- `Resource.combine(other)` has been removed. Use `Combine.zip(resource, other, Tuple2::tuple)` instead.
- In a modular application, replace `requires diesel;`, the automatic name of the 0.17 jar, with `requires com.github.tonivade.diesel;`.
- The package `com.github.tonivade.diesel.internal` isn't part of the API: it's exported only to `diesel-test`, and it can change in any release.

> Diesel is under active development. APIs and behavior may change between releases.

## Contents

- [Requirements](#requirements)
- [Installation](#installation)
- [Quick start: generate a DSL](#quick-start-generate-a-dsl)
- [The Program model](#the-program-model)
- [Composing programs](#composing-programs)
- [Errors and recovery](#errors-and-recovery)
- [Validation](#validation)
- [Concurrency](#concurrency)
- [Supervised background work](#supervised-background-work)
- [Shared state and synchronization](#shared-state-and-synchronization)
- [Asynchronous operations](#asynchronous-operations)
- [Cancellation and resource safety](#cancellation-and-resource-safety)
- [Resource management](#resource-management)
  - [Layers: building the context with resources](#layers-building-the-context-with-resources)
- [Retries, repetition and timing](#retries-repetition-and-timing)
  - [Schedules and time](#schedules-and-time)
  - [Delays and clocks](#delays-and-clocks)
  - [Testing with virtual time](#testing-with-virtual-time)
- [Evaluation](#evaluation)
- [Source](#source)
- [Easy Racer](#easy-racer)
- [License](#license)

## Requirements

- **Java 25**.
- Gradle or Maven, depending on your project.

Diesel uses modern Java APIs and language features. Make sure both the JDK used to compile your project and the compiler configuration target a compatible Java version.

## Installation

Diesel is published under the group `com.github.tonivade`, in three artifacts:

- **`diesel`**: the library.
- **`diesel-processor`**: the annotation processor that generates the DSLs. You only need it if you use `@Diesel`.
- **`diesel-test`**: utilities for tests, like [virtual time](#testing-with-virtual-time). You only need it in your tests.

All of them are Java modules. In a modular application, require the library with `requires com.github.tonivade.diesel;`, and the test utilities with `requires com.github.tonivade.diesel.test;`.

### Gradle (Kotlin DSL)

Add the library to the compile classpath, the processor to the annotation processor path, and the test utilities to the test classpath:

```kotlin
dependencies {
    implementation("com.github.tonivade:diesel:0.18")
    annotationProcessor("com.github.tonivade:diesel-processor:0.18")
    testImplementation("com.github.tonivade:diesel-test:0.18")
}
```

The processor supports incremental compilation. If a `@Diesel` interface inherits methods from another interface, compile with `-parameters`: otherwise, an incremental build can lose the names of their parameters, and the generated methods use `arg0`, `arg1`, etc.

```kotlin
tasks.withType<JavaCompile> {
    options.compilerArgs.add("-parameters")
}
```

For snapshot builds, add the Sonatype snapshots repository to your repositories configuration:

```kotlin
maven {
    url = uri("https://central.sonatype.com/repository/maven-snapshots/")
}
```

### Maven

Add the library as a dependency:

```xml
<dependency>
    <groupId>com.github.tonivade</groupId>
    <artifactId>diesel</artifactId>
    <version>0.18</version>
</dependency>
```

And the test utilities, if you need them:

```xml
<dependency>
    <groupId>com.github.tonivade</groupId>
    <artifactId>diesel-test</artifactId>
    <version>0.18</version>
    <scope>test</scope>
</dependency>
```

Configure the annotation processor in the Maven Compiler Plugin as well:

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-compiler-plugin</artifactId>
  <version><!-- use your project's compatible version --></version>
  <configuration>
    <annotationProcessorPaths>
      <path>
        <groupId>com.github.tonivade</groupId>
        <artifactId>diesel-processor</artifactId>
        <version>0.18</version>
      </path>
    </annotationProcessorPaths>
  </configuration>
</plugin>
```

## Quick start: generate a DSL

Annotate an interface that describes the capabilities your program needs. Diesel's annotation processor generates a companion DSL interface with static methods that return `Program` values.

```java
import com.github.tonivade.diesel.Diesel;

@Diesel
public interface Console {
    String readLine();
    void writeLine(String line);
}
```

By default, the generated interface is named `ConsoleDsl`. Its methods represent the original operations as programs, conceptually like this:

```java
public interface ConsoleDsl {
    static <S extends Console, E> Program<S, E, String> readLine() {
        return Program.access(state -> state.readLine());
    }

    static <S extends Console, E> Program<S, E, Unit> writeLine(String line) {
        return Program.inspect(state -> state.writeLine(line));
    }
}
```

Void-returning service methods use `Unit` as the program result, so they compose like any other successful operation without introducing a nullable `Void` value.

Compose the generated operations, then supply a concrete implementation of the context when evaluating:

```java
import static com.example.ConsoleDsl.*;
import static com.github.tonivade.diesel.Combine.pipe;

public class Main {
    public static void main(String... args) {
        var program = pipe(
            writeLine("What's your name?"),
            ignored -> readLine(),
            name -> writeLine("Hello " + name + "!")
        );

        Console console = new Console() {
            @Override
            public String readLine() {
                return IO.readln();
            }

            @Override
            public void writeLine(String line) {
                IO.println(line);
            }
        };

        program.eval(console);
    }
}
```

The example assumes the interface and generated DSL are in the indicated package; replace `com.example` with your package.

### Annotation options and supported return types

- `@Diesel` generates a DSL named after the annotated type with the `Dsl` suffix.
- `@Diesel("CustomName")` lets you choose the generated type name.
- `@Diesel(errorType = MyError.class)` sets the default error type used by generated programs. The default is `Void.class`, meaning no specific typed error is declared.
- Generic service methods are supported. Their type variables are carried into the generated methods; avoid naming service type variables `S` or `E`, which Diesel reserves for program context and error types.
- Methods returning ordinary values, `void`, `Result` values, or `CompletableFuture` values can be represented in the generated DSL. Subtypes of `Result` and `CompletableFuture` are supported, as are bounded wildcard return types when their bounds provide a usable value type. A method returning `void` is represented as `Program<S, E, Unit>`; `Void` is not a valid result type inside `Result` or `CompletableFuture`—use `Unit` instead. The processor also checks that the error type of a returned `Result` is compatible with the `errorType` declared by `@Diesel`.

For asynchronous DSL operations, Diesel bridges the future into program evaluation. Cancellation of a generated future-backed operation cancels the returned future; if the future is shared or cached, return a copy when cancellation must not affect other consumers.

## The Program model

The central type is:

```java
Program<S, E, T>
```

- `S` — the environment/context required to run an operation.
- `E` — the typed error returned by a failed program.
- `T` — the successful result.

Useful constructors include:

```java
Program.<MyContext, MyError, String>success("hello");
Program.<MyContext, MyError, String>failure(error);
Program.<MyContext, MyError, String>suspend(() -> buildNextProgram());
Program.<MyContext, MyError, Integer>attempt(() -> parseInput());
Program.<MyContext, MyError>task(() -> performSideEffect());
```

`success` and `failure` create completed program descriptions. `suspend` delays construction of the next program until evaluation, which is useful for recursive programs because recursion is handled by Diesel's interpreter rather than by recursively evaluating on the Java call stack. `attempt` captures thrown exceptions as failures; an overload lets you map exceptions to your own error type.

The interpreter uses an explicit continuation stack to process program composition. This makes deeply composed and suspended programs stack-safe without requiring a chain of nested Java calls. `Unit` is Diesel's single-value type for computations whose meaningful outcome is completion rather than a data value; `Program.task(...)`, `Program.sleep(...)`, and generated DSL methods returning `void` use it.

### Changing the environment: `local` and `provide`

A program can run inside another one that has a different environment. `local` derives its environment from the current one, and `provide` gives it a fixed one. This way, each program asks only for what it needs, and the application joins them without a context that implements every interface:

```java
record AppContext(Console.Service console, Random.Service random) {}

Program<Random.Service, Void, Integer> roll = Random.nextInt(6);

Program<AppContext, Void, Unit> game = pipe(
    local(roll, AppContext::random),
    number -> local(Console.writeLine("You got " + (number + 1)), AppContext::console)
);
```

The previous environment is restored when the inner program ends, however it ends. A program forked inside inherits the new environment.

## Composing programs

Import the combinators you use, or call them through `Combine`.

### Sequential composition: `pipe`, `flatMap`, and `map`

Use `pipe` to pass the successful result of one program to the next program. A failure short-circuits the pipeline.

```java
var greeting = pipe(
    readLine(),
    name -> writeLine("Hello " + name + "!"),
    _ -> writeLine("Welcome.")
);
```

Maybe it is clearer in a diagram how `pipe` works:

```mermaid
flowchart LR
   Program1 -- Result1 --> Program2
   Program2 -- Result2 --> Program3
   Program3 -- Result --> STOP[ ]

   style STOP  fill:#FFFFFF00, stroke:#FFFFFF00;
```

For two-step composition, `flatMap` is the core operation. Use `map` when the next step is a plain value-producing function, and `andThen` when the next program does not need the previous result.

`Combine` also provides `chain` for applying a sequence of value transformations and `sequence` and `traverse` for working with collections of programs. `traverse` calls its function when the program is evaluated, with each value once the program of the previous one has finished, and stops at the first failure. For the parallel versions, see [Parallel collections](#parallel-collections).

### Combining independent results: `zip`

Use `zip` when several programs can be evaluated in sequence and their results should be combined by a finisher:

```java
var combined = Combine.zip(
    loadUser(),
    loadPreferences(),
    (user, preferences) -> new UserView(user, preferences)
);
```

Maybe it is clearer in a diagram how `zip` works:

```mermaid
flowchart LR
   Program1 -- Result1 --> Finisher
   Program2 -- Result2 --> Finisher
   Program3 -- Result3 --> Finisher
   Finisher -- Result --> STOP[ ]

   style STOP  fill:#FFFFFF00, stroke:#FFFFFF00;
```

`zip` propagates a failure and calls the finisher only when all inputs succeed. Generated overloads support combining multiple programs.

For parallel combination, use `Concurrent.parZip` (see [Concurrency](#concurrency)).

## Errors and recovery

A program can represent a typed failure (`E`) or throw an exception while it runs. These are distinct mechanisms:

- `flatMapError` and `mapError` transform typed failures.
- `catchAll` catches thrown exceptions and lets you recover with another program.
- `foldMap` handles both typed failure and success by returning a program from either branch.
- `fold` handles both branches and maps them to a value.
- `materialize` returns the `Result` as the value, typed failure included, so the program can't fail with a typed error.
- `peek` and `peekError` allow observation of a successful value or typed error without changing it.

Example of recovering from an exception:

```java
var safe = riskyOperation()
    .catchAll(error -> fallbackOperation());
```

Example of mapping a typed error:

```java
var userFacing = loadUser()
    .mapError(error -> new PublicError(error.message()));
```

## Validation

Diesel includes `Validation` and `Validator` for validating values and accumulating validation errors.

A validator selects a property, checks it with a predicate, and provides an error when the check fails:

```java
record User(Integer id, String name) {}

var user = new User(null, null);

var validation = Program.validate(
    user,
    Validator.ofField(User::id, id -> id != null, "Id must not be null"),
    Validator.ofField(User::name,
        name -> name != null && !name.isBlank(),
        "Name must not be blank")
);

validation.eval(); // Failure[error=[Id must not be null, Name must not be blank]]
```

When all validators pass, validation succeeds with the original value. When checks fail, their errors are accumulated in the invalid validation result instead of stopping at the first invalid field. You can then convert or compose that result as a `Program`.

## Concurrency

The `Concurrent` class provides combinators for running programs concurrently. Overloads without an explicit executor use a shared default executor backed by **virtual threads**. Overloads accepting an `Executor` let you control scheduling.

```java
import static com.github.tonivade.diesel.Concurrent.*;

var userAndOrders = parZip(
    loadUser(),
    loadOrders(),
    (user, orders) -> new UserAndOrders(user, orders)
);

var allChecks = parAll(checkPermissions(), checkAccount(), checkLimits());
```

Available combinators include:

- **`parZip`** — run programs in parallel and combine their successful results.
- **`parAll`** — run all programs in parallel and ignore their values.
- **`parSequence`** — run a collection of programs in parallel and collect their successful values.
- **`parTraverse`** — call a function with each value of a collection, and run the resulting programs in parallel.
- **`parSequenceN`** / **`parTraverseN`** — like the previous two, but with no more than `n` programs running at the same time.
- **`parAny`** — return the first successful result among multiple programs.
- **`either`** — race two programs and return the first one to finish without an error/exception.
- **`race`** — race two programs and return the first one to finish, including a failure.

The `either` and `race` results are represented by `Either`, distinguishing which branch won. The difference is important: `either` waits for the first branch that completes successfully, while `race` is won by the first branch to finish.

The parallel collection combinators are fail-fast: when one child fails, the others are cancelled. Diesel waits for cancelled children to stop and run their finalizers before the combined program completes. Cancellation is cooperative: arbitrary code already running inside ordinary `task` or `supply` does not automatically stop in the middle of a blocking call.

### Parallel collections

Use `parTraverseN` to process a collection in parallel without starting everything at once, like when calling a service that limits the number of connections:

```java
// no more than 4 requests at the same time
var users = parTraverseN(4, id -> loadUser(id), userIds);
```

The results are in the order of the values, whatever the order in which the programs finish. The function is called for each value just before its program starts. If one program fails, the ones running are cancelled and the rest never start.

`parTraverse` has no limit, and `parSequence` and `parSequenceN` receive the programs already created instead of a function.

### Fibers

`fork()` starts a program asynchronously and returns a `Fiber<E, T>`, rather than exposing its underlying future. A fiber represents the lifecycle of that execution:

- `join()` waits for its result and propagates its typed failure or exception.
- `cancel()` requests cancellation and waits until the program has stopped and its finalizers have run.
- `poll()` checks whether it has completed and, if so, returns its `Outcome` without waiting.

If a fiber finishes before it observes cancellation, its completed result is preserved. Canceling a fiber does not turn a successfully completed computation into a canceled one.

Forks are structured: a program that runs in a fiber, like a forked program, a branch of a parallel combinator such as `parZip`, or a supervised program, owns the forks it starts. When it finishes, for any reason, its forks that are still running are cancelled, and it waits for their finalizers before it completes. Join a fork if its result is needed, or start it with `forkDaemon()` (or `forkDaemon(executor)`) if it must keep running after the program finishes:

```java
Program<Void, Void, String> handler = pipe(
    forkDaemon(refreshCache()), // runs until it ends on its own: its fiber isn't needed
    _ -> fork(sendMetrics()),   // cancelled when the handler finishes, if still running
    _ -> handleRequest()
);

// the handler runs in a fiber, so it owns the forks it starts
var response = pipe(fork(handler), fiber -> fiber.join());
```

A daemon runs until it finishes or its fiber is cancelled, so keep its fiber if you may need to stop it, or use a [Supervisor](#supervised-background-work) when its lifetime must be bounded by a scope.

A program evaluated directly with `eval()` doesn't run in a fiber, so its forks have no parent: they keep running after `eval` returns, unless they are joined or cancelled. Forks started from a finalizer or an uncancelable region have no parent either.

To choose a custom executor:

```java
Executor executor = Executors.newFixedThreadPool(8);

var result = parZip(
    firstOperation(),
    secondOperation(),
    (first, second) -> combine(first, second),
    executor
);
```

Choose an executor appropriate to the work. Virtual threads are a good default for blocking I/O; a bounded platform-thread pool may be more appropriate for CPU-bound work or when you need an explicit concurrency limit.

> [!WARNING]
> A program that waits keeps its thread while it waits. If a program running on a bounded pool waits for other programs on **the same pool**, every thread can end up waiting for work that is still queued, and nothing finishes. It happens when parallelism is nested, with `join`, `parZip`, `timeout`, or any other operation that forks and waits:
>
> ```java
> Executor pool = Executors.newFixedThreadPool(1);
>
> // blocks forever: the fork keeps the only thread while it waits for the programs of parZip
> pipe(
>     fork(parZip(first(), second(), (a, b) -> combine(a, b), pool), pool),
>     fiber -> fiber.join()
> );
> ```
>
> A bigger pool only makes it less likely. Use the bounded pool just for the innermost programs, which don't wait for others, and the default virtual threads for the ones that do. To limit concurrency without a bounded pool, use [`parTraverseN`](#parallel-collections) or a [`Semaphore`](#semaphores-semaphore).

### Diesel and Java's structured concurrency

Java's structured concurrency (`StructuredTaskScope`, final in Java 28, due in March 2027, JEP 543)
and Diesel share the same principle: concurrent tasks have an owner, they can't outlive it unless
they're started to do so (see [Fibers](#fibers) for the forks with no owner in Diesel), and when one
of them fails, its siblings are cancelled. The difference is in how you write them: a
`StructuredTaskScope` is a block of imperative code that forks threads and waits for them, while in
Diesel the concurrency is part of a program, which is a value.

The same example in both styles, two calls in parallel that fail together:

```java
// StructuredTaskScope (Java 28)
Response response(String id) throws ExecutionException, InterruptedException {
  try (var scope = StructuredTaskScope.open()) {
    Subtask<User> user = scope.fork(() -> findUser(id));
    Subtask<Order> order = scope.fork(() -> findOrder(id));
    scope.join(); // throws if one fails, after cancelling the other
    return new Response(user.get(), order.get());
  }
}

// Diesel
Program<Context, AppError, Response> response(String id) {
  return parZip(findUser(id), findOrder(id), Response::new);
}
```

| | `StructuredTaskScope` | Diesel |
|---|---|---|
| **Scope** | A `try`-with-resources block: `close()` waits until every subtask has finished | The program that forks: a fiber owns its forks, and so does each branch of `parZip`, `parAll`, etc. |
| **When it runs** | Right away, when the code reaches it | When the program is evaluated, and again on each evaluation |
| **Failure policy** | A `Joiner`: `awaitAllSuccessfulOrThrow` (the default), `allSuccessfulOrThrow`, `anySuccessfulOrThrow`, `allUntil`, or a custom one | A combinator: `parZip`, `parAll` and `parSequence` (all succeed), `parAny` (any one succeeds), `either` and `race` |
| **Errors** | Exceptions: with the default `Joiner`s, `join()` throws a checked `ExecutionException` with the failure as its cause | Typed failures (`E`) kept separate from exceptions |
| **Cancellation** | Interrupting the threads of the subtasks, so blocking calls that respond to interruption stop | Cooperative, at each step of the program and in its waits: sleeps, futures, queues, semaphores. A blocking call inside `task` or `supply` isn't interrupted, unless it's an `interruptibleTask` |
| **Cleanup** | `try`/`finally` inside each subtask | `bracket`, `Resource`, `onExit` and `ensuring`, which receive the `Outcome`, and the owner waits for them |
| **Timeouts** | One for the whole scope: `open(cf -> cf.withTimeout(duration))` | `timeout`/`timeoutFail` on any program, at any level |
| **Bounded parallelism** | Not included: use a `Semaphore` | `parTraverseN`, `parSequenceN` |
| **Escaping the scope** | Not allowed | `forkDaemon()`, or a `Supervisor` bounded by its own scope |
| **Context** | `ScopedValue`, inherited by the subtasks | The environment `S` of the program, with `local` and `provide` |
| **Testing time** | Real time | Virtual time with [`TestClock`](#testing-with-virtual-time) |

In both, the subtasks run in virtual threads by default. Code that doesn't respond to cancellation,
like a CPU-bound loop, finishes before its task can stop, and in Diesel, so does a blocking call
inside an ordinary `task` or `supply`.

## Supervised background work

A normal `fork()` from a program that runs in a fiber creates a child fiber whose lifetime is linked to that program: when it finishes or is cancelled, the child is cancelled too. Use `Supervisor` when background work must be allowed to outlive the request or program that started it, while still having an explicit owner responsible for shutting it down.

A supervisor is acquired as a `Resource`. This makes its scope explicit: when the resource is released, it stops accepting new programs and waits for every program it admitted to finish shutting down.

```java
var server = Supervisor.<MyContext, MyError>make().use(supervisor ->
    pipe(
        supervisor.supervise(sendNotification()),
        _ -> handleRequest()
    )
);
```

The program returned by `supervise(program)` starts the work and returns its `Fiber`. The caller can keep that fiber to `join()`, `cancel()`, or `poll()` it. A supervised program's typed failures and exceptions do not fail the supervisor or other supervised programs; observe them through the returned fiber.

There are two shutdown policies:

- `Supervisor.make()` (equivalent to `make(false)`) cancels programs that are still running when the supervisor is released, then waits for their cancellation and finalizers to finish.
- `Supervisor.make(true)` waits for supervised programs to finish naturally instead of cancelling them. Release can therefore wait indefinitely if one of them never completes.

The release runs to completion even if the program using the supervisor is cancelled. While release is in progress, the supervisor is already closed, so attempts to start more work fail with `SupervisorClosedException`.

A custom executor can be supplied with `Supervisor.make(await, executor)`, or per program with `supervise(program, executor)`. If an executor rejects a task, the returned fiber completes with that failure. A supervised program's own `fork()` children follow the ordinary fiber rules: they are cancelled when the supervised program finishes or is cancelled, so they never outlive the supervisor, unless they are started with `forkDaemon()`. To let one of them outlive the supervised program, but not the supervisor, supervise it with the same supervisor.

See [SupervisorExample.java](examples/SupervisorExample.java) for a complete example with a heartbeat that is cancelled on shutdown and notifications that are allowed to finish.

## Shared state and synchronization

Diesel provides primitives for coordinating programs that share state or wait for each other.

### Atomic references: `Ref`

`Ref<A>` is a mutable, thread-safe reference intended for storing immutable values. Its operations are programs, so reads and updates participate in normal composition, cancellation, and evaluation.

Create a reference inside a program with `Ref.make(initialValue)` when each evaluation must get independent state, or use `Ref.of(initialValue)` to create one immediately:

```java
var counter = Ref.<Void, Void, Integer>make(0)
    .flatMap(ref -> Combine.pipe(ref.update(n -> n + 1), _ -> ref.get()));

counter.evalOrElseThrow(); // 1
```

Available operations include:

- `get()` — read the current value.
- `set(value)` — replace it.
- `getAndSet(value)` — replace it and return the previous value.
- `update(function)` — atomically update it.
- `updateAndGet(function)` — update it and return the new value.
- `getAndUpdate(function)` — update it and return the previous value.
- `modify(function)` — atomically compute a result and a replacement value, returning the result.

Updates are atomic. Functions passed to `update`, `updateAndGet`, `getAndUpdate`, and `modify` may be invoked more than once under contention, so keep them free of side effects.

### One-shot synchronization: `Deferred`

`Deferred<A>` starts empty and can be completed once. Programs calling `get()` wait for the value; completing it wakes all current waiters. A later completion returns `false` and leaves the original value unchanged.

```java
var exchange = Combine.pipe(
    Deferred.<Void, Void, String>make(),
    deferred -> Combine.pipe(
        Concurrent.fork(deferred.get()),
        waiter -> Combine.pipe(
            deferred.complete("ready"),
            _ -> waiter.join()
        )
    )
);

exchange.evalOrElseThrow(); // "ready"
```

The main operations are:

- `get()` — wait for the value; returns immediately if it is already available.
- `complete(value)` — set the value once and wake waiting programs; returns whether this call completed it.
- `tryGet()` — inspect the value without waiting, as an `Optional<A>`.
- `Deferred.make()` — create a fresh deferred when the returned program is evaluated.
- `Deferred.create()` — create an empty deferred immediately.

A program waiting in `get()` can be cancelled without cancelling other waiters or changing the deferred value. The value cannot be `null`. Waiting holds a thread, which is inexpensive with virtual threads; avoid waiting forever inside an uncancelable region.

### Concurrent queues: `Queue`

`Queue<A>` is a concurrent FIFO queue. Create a bounded queue with `Queue.bounded(capacity)` or an unbounded one with `Queue.unbounded()`. Use `Queue.makeBounded(capacity)` and `Queue.makeUnbounded()` when the queue should be allocated freshly during program evaluation.

- `offer(value)` waits while a bounded queue is full; `tryOffer(value)` returns immediately with `false` when it is full.
- `take()` waits for an element; `tryTake()` returns immediately with an `Optional`.
- `takeOrClosed()` waits for an element or returns an empty `Optional` when a closed queue has been drained.
- `close()` stops new offers while allowing already queued elements to be consumed.
- `size()`, `capacity()`, `isEmpty()`, `isFull()`, and `isClosed()` inspect the queue.

Waiting offers and takes are cancelable. Canceling a waiting take does not lose an element that was concurrently handed to it: the element is returned to the queue. Elements cannot be `null`. Operations on a closed queue that cannot complete raise `QueueClosedException` as an exception, not as a typed error.

### Semaphores: `Semaphore`

`Semaphore` controls concurrent access with a number of permits. Acquisition is FIFO and acquiring multiple permits is atomic: a waiter receives all requested permits or none of them. A waiter at the head of the queue can therefore prevent smaller requests behind it from proceeding.

```java
var semaphore = Semaphore.of(4);

var limited = semaphore.withPermit(callRemoteService());
var limitedBatch = semaphore.withPermits(2, processBatch());
```

Use `acquire()` / `acquire(n)` and `release()` / `release(n)` for manual coordination, or `tryAcquire()` when acquisition must not wait. `withPermit` and `withPermits` release their permits even when the protected program fails or is canceled. Acquisitions are cancelable; permits granted concurrently with cancellation are returned.

### Count-down latches: `CountDownLatch`

`CountDownLatch` lets programs wait until a number of operations have completed. It's created with a count; each `countDown()` decreases it, and the programs waiting in `await()` are released when it reaches zero. The count never increases, so a latch can be used only once.

```java
var program = pipe(
    CountDownLatch.<Void, Void>make(workers.size()),
    latch -> pipe(
        traverse(id -> fork(worker(id).andThen(latch.countDown())), workers),
        _ -> latch.await()
    )
);
```

Use `CountDownLatch.of(count)` to create one immediately, and `getCount()` to read the current count. A program waiting in `await()` can be cancelled, like by a `timeout`, without affecting the latch or the other programs waiting on it.

### Cyclic barriers: `CyclicBarrier`

`CyclicBarrier` makes a fixed number of programs, its parties, wait for each other: each one calls `await()` when it reaches the barrier, and all of them are released when the last one arrives. Then the barrier starts a new generation, so it can be used again, for example at the end of every phase of a computation:

```java
var program = pipe(
    CyclicBarrier.<Void, Void>make(3),
    barrier -> parAll(
        phases(barrier, 1),
        phases(barrier, 2),
        phases(barrier, 3)
    )
);
```

If a waiting participant is cancelled, like when its `timeout` expires, the barrier is broken: the other participants waiting, and every participant that arrives later, fail with `CyclicBarrier.BrokenBarrierException`. A broken barrier stays broken until `reset()`, which also fails the participants still waiting. `isBroken()`, `getWaiting()`, and `getParties()` inspect the barrier.

## Asynchronous operations

Diesel can wait for external asynchronous work and integrate it into a program.

### Wait for a future

`Program.join(future)` waits for a `CompletableFuture<Result<E, T>>`. Cancelling the waiting program does **not** cancel the original future. Generated DSL methods can also return `CompletableFuture<Result<E, T>>` directly; Diesel unwraps the `Result` into the program's typed success or failure. This works with subclasses of `CompletableFuture` and `Result` as well.

### Register a cancelable asynchronous operation

Use `Program.asyncCancelable` when you can provide a cancellation action for the underlying operation:

```java
Program.<MyContext, MyError, String>asyncCancelable((context, callback) -> {
    var request = startRequest(context, callback);
    return Program.task(() -> request.cancel());
});
```

The registration function starts the operation, completes the supplied callback future when the result is ready, and returns a program that cancels the operation. If the Diesel program is cancelled while waiting, that canceler runs before cancellation continues. It is not run after normal completion. The registration function must return a non-null canceler; if it throws after starting external work, it is responsible for cleaning that work up.

Use `Program.async` when cancellation should stop waiting but the external operation should continue.

### Fork a program

`fork()` runs a program asynchronously and returns a `Fiber<E, T>`. The no-argument overload uses Diesel's default executor; `fork(executor)` lets you choose one. Use `Fiber.join()` to await the result, `Fiber.cancel()` to cancel and wait for cleanup, and `Fiber.poll()` to inspect completion without waiting. If the program that forks it runs in a fiber, the new fiber is its child: it's cancelled when that program finishes or is cancelled (see [Fibers](#fibers)). Use `forkDaemon()` or `forkDaemon(executor)` when the work must outlive its starter, or a [Supervisor](#supervised-background-work) when that work must still have an owner.

### Timeout and sleep

`timeout(Delay)` runs a program with a time limit and uses the default executor; an overload lets you supply an executor. If the time expires, the program is cancelled and a `TimeoutException` is raised, which is not a typed failure, so `retry` ignores it. Use `timeoutFail` to fail with your own error instead:

```java
var response = callRemoteService()
    .timeoutFail(Delay.ofSeconds(1), () -> new RequestTimeout())
    .retry(3); // retries after a timeout too
```

`sleep(Delay)` represents a delay as a program, so the delay composes with the same cancellation and error-handling behavior as other operations.

## Cancellation and resource safety

Cancellation is cooperative and integrated with the interpreter. A cancelled program stops at its next cancellation point, unwinds its continuation stack, and runs registered finalizers. A running arbitrary Java function is not forcibly stopped unless the operation itself supports interruption or cancellation. Fatal JVM errors such as `VirtualMachineError` (including `OutOfMemoryError` and `StackOverflowError`) are rethrown rather than converted into ordinary program failures; `catchAll` does not recover from them and finalizers are not run after such a fatal error.

### Finalizers: `ensuring`, `onCancel`, and `onExit`

- `ensuring(finalizer)` runs the finalizer after success, typed failure, an exception, or cancellation.
- `onCancel(finalizer)` runs the finalizer only when the program is cancelled.
- `onExit(finalizer)` runs a finalizer for every termination outcome and passes it an `Outcome<E, T>`: `Succeeded`, `Failed`, `Errored`, or `Canceled`.
- Finalizers themselves are uncancelable, so cleanup is allowed to finish.

### Bracketed resources

Use `bracket` when a resource must be acquired and reliably released. Use `bracketCase` when the release action also needs the final `Outcome` (for example, to commit on success and roll back otherwise):

```java
var program = Combine.bracket(
    acquireConnection(),
    connection -> useConnection(connection),
    connection -> releaseConnection(connection)
);
```

The release action is protected against cancellation and runs after the use program finishes, fails, throws, or is cancelled. This is the preferred shape for resource lifecycles that must not leak.

### Uncancelable regions

An uncancelable region defers cancellation until the protected computation completes. Use it sparingly, especially around potentially blocking operations, because cancellation must wait for that region to finish.

### Interruptible tasks

`Program.interruptibleTask(action)` runs an interruptible action on the common fork-join pool. Its executor overload allows you to choose a different executor, including one backed by virtual threads. When cancellation occurs, the running thread is interrupted and Diesel waits for the action to return before running finalizers. If the action ignores interruption, cancellation waits for it to finish.

Use this for blocking actions that respond correctly to thread interruption. For ordinary tasks, cancellation does not automatically interrupt arbitrary Java code.

## Resource management

`Resource<S, E, A>` describes a value together with the program that acquires it and the action that releases it. Acquisition is lazy: each call to `use` acquires a fresh resource, and release always runs after use, including on typed failure, exception, or cancellation.

```java
var connection = Resource.make(
    acquireConnection(),
    conn -> Program.task(conn::close));

var query = connection.use(conn -> executeQuery(conn));
```

Resources can be composed with `map`, `evalMap`, `evalTap`, `flatMap`, and `either`, and combined with `Combine.zip` and `Concurrent.parZip`. When resources are composed, they are released in reverse order of acquisition. `Resource.from(...)` can adapt `AutoCloseable` values or values with an explicit release action, and `Resource.background(program)` manages a background program for the duration of its use.

Use `Resource.makeCase(acquire, release)` when cleanup depends on how the resource was used. The release function receives an `Outcome`, which distinguishes `Succeeded`, `Failed`, `Errored`, and `Canceled`; this is useful for committing a transaction on success and rolling it back otherwise. `Resource.makeFull` and `makeCaseFull` allow selected waits during acquisition to be cancelable while keeping the acquisition/release protocol safe. Acquisition is otherwise uncancelable once it starts, so successfully acquired resources can always be released. `Resource.background(program)` manages a background fiber for the duration of a resource use.

### Layers: building the context with resources

Resources also build the context that programs need, like the layers of other effect systems. A resource has its own context, so it can depend on the values of other resources:

- **`andThen(next)`** acquires the next resource with the value of this one as its context, and releases it before this one.
- **`local(mapper)`** derives the context of a resource from another one, and **`provide(context)`** gives it a fixed one, like with [programs](#changing-the-environment-local-and-provide).
- **`Combine.zip(r1, r2, ..., finisher)`** acquires from 2 to 9 independent resources, one after the other, and **`Concurrent.parZip(r1, r2, ..., finisher)`** acquires them in parallel. They're released in reverse order, and if one of them fails or is cancelled, the ones already acquired are released.

The context of an application is usually a record that implements the service interfaces its programs require, built by zipping the resources of each service. A program runs with it through `use` and `provide`:

```java
record GameContext(Console.Service console, Random.Service random, GameRepository repository)
    implements Console.Service, Random.Service {
  // delegates each method to its service
}

static Resource<Config, GameError, GameContext> gameContext() {
  return zip(consoleResource(), randomResource(), repositoryResource(), GameContext::new);
}

static Program<Config, GameError, Unit> application() {
  return gameContext().use(context -> game().provide(context));
}
```

The complete example is [`Game.java`](examples/Game.java).

Each use of a resource acquires it again. To share a value among several resources, `flatMap` acquires it once, before the others:

```java
database.flatMap(db -> zip(repository.provide(db), audit.provide(db), Services::new))
```

and `memoize()` acquires it lazily, at most once, the first time it's used, and releases it when the outer resource is released. If nothing uses it, it's never acquired:

```java
database.memoize().use(db -> traverse(request -> request.needsDatabase()
    ? db.use(request::query)
    : request.answer(), requests))
```

The inner resource must be used only while the outer one is in use: afterwards, using it fails with an `IllegalStateException`.

## Retries, repetition and timing

Programs can express common control-flow policies without executing them during construction.

```java
var retried = callRemoteService()
    .retry(3, Delay.ofSeconds(1));

var repeated = refreshCache()
    .repeat(5, Delay.ofSeconds(10));

var measured = computeReport().timed();
```

- **`retry(n)`** retries after typed failure up to the configured number of retries. The original attempt is not counted as a retry.
- **`retry(n, delay)`** waits for the given `Delay` between retries; `retry(schedule)` takes a [`Schedule`](#schedules-and-time) instead.
- **`repeat(n)`** repeats after successful completion the configured number of additional times. `repeat(n, delay)` waits for the given `Delay` between repetitions, and `repeat(schedule)` takes a `Schedule`.
- **`timed()`** returns the program's result together with elapsed-time information.
- **`memoized()`** creates a program that caches its first evaluated success or typed failure for subsequent evaluations.

Retries and repetition re-evaluate the underlying program, so effects in that program can happen more than once.

### Schedules and time

`Schedule<S, I>` is a reusable policy that decides whether to continue and how long to wait before the next attempt. Use it with `Program.retry(schedule)`, `Program.repeat(schedule)`, or `Resource.retry(schedule)`. Built-in policies include `stop()`, `forever()`, `recurs(n)`, `spaced(delay)`, and `exponential(base, factor)`. Policies can be combined with `and` and `or`, constrained with `whileInput` and `untilInput`, jittered, or capped with a maximum delay. Retry policies handle typed program failures; exceptions thrown by the program are not typed failures and are not retried by `retry`.

For example:

```java
var retryPolicy = Schedule.<Void, MyError>recurs(5)
    .and(Schedule.exponential(Delay.ofMillis(100), 2.0).capped(Delay.ofSeconds(5)))
    .jittered(0.2, Program.success(0.5));

var retried = callRemoteService().retry(retryPolicy);
```

### Delays and clocks

`Delay` is an immutable, non-negative duration value with factories for hours through nanoseconds, conversion from `Duration`, comparison, and scaling. It saturates at one year; `Delay.MAX` represents an unbounded wait for operations such as `sleep` and `timeout`.

`Clock.Service` provides wall-clock time (`currentTime()` and `now()`) and monotonic time (`nanoTime()`). `Clock.currentTime()`, `Clock.now()`, and `Clock.nanoTime()` expose those values as programs. `Clock.timed(program)` and `Clock.timedResult(program)` measure elapsed time using the clock supplied by the context, which makes time-dependent code easier to test.

### Testing with virtual time

`TestClock`, in the [`diesel-test`](#installation) artifact, evaluates programs with a clock that moves without waiting. The delays of `sleep`, `timeout`, `retry`, and `repeat` expire when the clock reaches them, and `timed` measures virtual time, so a test of a retry with an hour between attempts takes no real time.

`run` moves the clock until the program ends:

```java
var clock = TestClock.create();

var result = clock.run(request.retry(3, Delay.ofHours(1)).timed());
```

`evalAsync` starts the program, and `advance` moves the clock, to check what happens in between:

```java
var future = clock.evalAsync(program);

clock.advance(Delay.ofMinutes(59));
assertThat(future).isNotDone();
clock.advance(Delay.ofMinutes(1));
assertThat(future).isDone();
```

`awaitIdle()` waits until all the programs are idle without moving the clock, and `pendingDelays()` returns how many delays haven't expired yet. `TestClock` is also a `Clock.Service` with the same time, so the programs that read the time from their context need it there: `clock.run(Clock.now(), clock)`.

The clock moves from one delay to the next, and only when all the programs are idle: each one has finished, or waits for a delay or for another program. Keep in mind that:

- Only the delays of the library are virtual. `Thread.sleep` takes real time, and the clock waits for it, up to 5 seconds.
- A program that waits for something external, like a future completed by another library, looks idle, so the clock doesn't wait for it. Replace it in the test.
- To limit how many programs run at the same time, use `clock.executor(n)`. With any other executor, except the default one, the clock can move too early if the machine is very busy.
- Create a clock for each test: the programs that are still running keep using it.

## Evaluation

Creating and composing a program is lazy; effects run when you evaluate it.

```java
Result<MyError, String> result = program.eval(context);
```

- `eval()` evaluates without a context (equivalent to a null state).
- `eval(context)` evaluates using the supplied context and returns `Result<E, T>`.
- `evalOrElseThrow()` returns the success value or throws on failure: the error itself if it's an exception, or a `NoSuchElementException` with the error in its message.
- `evalOrElseThrow(mapper)` maps a typed error to the exception to throw.
- `evalAsync()`, `evalAsync(context)`, and `evalAsync(context, executor)` evaluate the program on an executor, virtual threads by default, and return a `Future<Result<E, T>>`.
- `evalAsyncOutcome(callback)` does the same, and calls the callback with the `Outcome` when the program ends. It has overloads for the context and the executor.

Prefer inspecting the `Result` when the error is part of normal application control flow. Use `evalOrElseThrow` at boundaries where exception-based handling is appropriate.

### Asynchronous evaluation

`evalAsync` is the way to start a program from code that isn't a program, and keep control of it:

```java
Future<Result<MyError, String>> future = program.evalAsync(context);

future.cancel(true); // cancels the program and waits for its finalizers
```

- `get()` returns a typed failure as a failed `Result`. An exception is thrown inside an `ExecutionException`, and a cancelled program throws a `CancellationException`.
- `get` with a timeout stops waiting, but the program keeps running. Use `timeout` to limit the program.
- The program runs in a fiber, so it owns its forks: those still running when it finishes are cancelled, unlike with `eval()`.

## Source

`Source<S, E, T>` is a lazy sequence of `Program`s, similar to a stream in fs2 or ZIO Streams.
Each element is a `Program<S, E, T>` that is evaluated one at a time, only when the source is
traversed, so a `Source` can be infinite and its elements can have effects and fail.

A `Source` is **cold**: nothing is memoized between traversals, so each traversal (`foldLeft`,
`toList`, ...) evaluates the programs again, including their effects. Elements can't be `null`.

```java
var program = Source.<Void, Void, Integer>iterate(1, x -> x + 1)
    .filter(x -> x % 2 == 0)
    .map(x -> x * x)
    .take(5)
    .toList();

program.evalOrElseThrow(); // [4, 16, 36, 64, 100]
```

### Creating a source

| Method | Description |
|---|---|
| `Source.empty()` | A source with no elements |
| `Source.of(value)` / `Source.of(values...)` | A source with the given values |
| `Source.eval(program)` | A source with one program |
| `Source.nonEmpty(head, tail)` | A source with a head program and a tail source |
| `Source.supply(supplier)` | Obtains the program lazily, when traversed |
| `Source.suspend(supplier)` | Obtains the source lazily, when traversed |
| `Source.iterate(seed, f)` | Infinite source: `seed`, `f(seed)`, `f(f(seed))`, ... |
| `Source.iterate(supplier)` | Infinite source calling the supplier for each element |
| `Source.from(iterable)` | From an `Iterable`, calling `iterator()` on each traversal |
| `Source.fromIterator(supplier)` | From an iterator obtained on each traversal |
| `Source.fromStream(supplier)` | From a `Stream` obtained on each traversal |

`from`, `fromIterator` and `fromStream` obtain the iterator inside the evaluation, not when the
source is built, so the source can be traversed more than once if the supplier creates a new one.
Inside a traversal the elements are memoized, so a tail obtained with `split()` can be traversed
several times without advancing the iterator again.

### Transforming a source

```java
Source<Void, String, Integer> source = Source.of(1, 2, 3, 4);

source.map(x -> x * 2);                          // 2, 4, 6, 8
source.mapEval(x -> Program.success(x + 1));     // effectful map: 2, 3, 4, 5
source.flatMap(x -> Source.of(x, x * 10));       // 1, 10, 2, 20, ...
source.filter(x -> x % 2 == 0);                  // 2, 4
source.filterNot(x -> x % 2 == 0);               // 1, 3
source.collect(x -> x % 2 == 0, x -> x * 10);    // filter + map: 20, 40
source.take(2);                                  // 1, 2
source.drop(2);                                  // 3, 4
source.takeWhile(x -> x < 3);                    // 1, 2
source.dropWhile(x -> x < 3);                    // 3, 4
```

### Combining sources

```java
Source.zip(Source.of("a", "b"), Source.of(1, 2, 3)); // (a, 1), (b, 2)
Source.zipWithIndex(Source.of("a", "b", "c"));       // (a, 0), (b, 1), (c, 2)
Source.interleave(Source.of(1, 2, 3), Source.of(4, 5, 6)); // 1, 4, 2, 5, 3, 6

Source.of(1, 2).concat(Source.of(3));  // 1, 2, 3
Source.of(2, 3).prepend(Program.success(1)); // 1, 2, 3
Source.of(1, 2).append(Program.success(3));  // 1, 2, 3
```

`concat` and `append` can be used in a loop: the concatenations are reassociated, so traversing
a source built with 100,000 of them is linear.

### Consuming a source

A source does nothing until you build a `Program` that traverses it and evaluate it:

```java
Source<Void, Void, Integer> source = Source.of(1, 2, 3);

source.toList();                      // Program<Void, Void, List<Integer>>
source.foldLeft(0, Integer::sum);     // Program<Void, Void, Integer>
source.headOption();                  // Program<Void, Void, Optional<Integer>>
source.split();                       // head program and tail source, without evaluating the head
```

`foldRight` receives the folded remainder as a `Program`, so it is stack safe and can stop early,
even on an infinite source:

```java
var exists = Source.<Void, Void, Integer>iterate(0, x -> x + 1)
    .foldRight(
        Program.<Void, Void, Boolean>success(false),
        (x, rest) -> x > 3 ? Program.success(true) : rest);

exists.evalOrElseThrow(); // true, only 5 elements are evaluated
```

### Things to keep in mind

- **`tail()` and `drop(n)` evaluate the discarded elements**, so their effects happen and their
  failures are propagated. Use `split()` to get the remaining source without evaluating the head.
- **`take(n)` doesn't evaluate the element after the last one taken**, so it stops filters and
  infinite sources safely.
- **`head()` of an empty source raises a `NoSuchElementException`** (it is thrown, not a failure of
  type `E`). Use `headOption()` or `split()` to handle it without an exception.
- **The `begin` of `foldLeft` is shared by every evaluation**, so it must be immutable. For a
  mutable accumulator create it inside the evaluation, like `toList()` does:
  `Program.suspend(() -> source.foldLeft(new ArrayList<>(), ...))`.
- **`fromStream` never closes the stream.** If it holds a resource, acquire it with
  `Combine.bracket`:

```java
Program<Void, String, String> readFile(String file) {
  return Combine.bracket(
      Program.supply(() -> newBufferedReader(file)),
      reader -> Source.<Void, String, String>fromStream(reader::lines)
          .foldLeft("", (a, b) -> a + '\n' + b));
}
```

- Traversals are programs, so everything else works with them: `timeout`, `retry`, `catchAll`,
  cancellation, `parZip`, etc. For example, `source.foldLeft(...).timeout(Delay.ofMillis(100))`
  stops the traversal of an infinite source.
- The same tail must not be traversed concurrently (from two forks): the iterator behind
  `from*` isn't thread-safe.

## Easy Racer

Diesel implements all the concurrency scenarios defined by the [Easy Racer](https://github.com/jamesward/easyracer) project.

You can check out the [implementation](https://github.com/jamesward/easyracer/blob/main/java-diesel/src/main/java/es/tonivade/racer/Scenarios.java) to see Diesel's concurrency features in action.

## License

Diesel is distributed under the [MIT License](LICENSE).
