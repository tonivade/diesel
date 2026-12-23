/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */

/**
 * Diesel is a Java library for describing effectful programs, composing them sequentially or
 * concurrently, and generating type-safe domain-specific language (DSL) APIs with an annotation
 * processor.
 *
 * <p>The central abstraction is {@link Program}, a lazy description of a computation that requires
 * a context, may fail with a typed error, and can produce a value. A program does not execute its
 * effects when it is created or composed. Evaluation starts only when an evaluation method such as
 * {@link Program#eval(Object)} or {@link Program#evalOrElseThrow()} is called.
 *
 * <p>Diesel targets Java 25 and uses virtual threads by default for its concurrent combinators.
 * The API is designed around explicit effects, typed failures, cooperative cancellation, and
 * reliable resource cleanup.
 *
 * <h2>Generating a domain-specific language</h2>
 *
 * <p>Annotate an interface describing the capabilities required by an application with
 * {@link Diesel}. The annotation processor, published in its own artifact,
 * {@code diesel-processor}, generates a companion interface whose static methods expose those
 * operations as {@link Program} values.
 *
 * <pre>{@code
 * @Diesel
 * public interface Console {
 *   String readLine();
 *   void writeLine(String line);
 * }
 * }</pre>
 *
 * <p>By default, the generated interface is named after the annotated type with a {@code Dsl}
 * suffix. The {@link Diesel#value()} attribute customizes that name, and
 * {@link Diesel#errorType()} selects the default typed error used by generated programs.
 * Generic methods, varargs, methods declaring thrown exceptions, and methods returning ordinary
 * values, {@code void}, {@link Result}, or {@link java.util.concurrent.CompletableFuture} are
 * supported.
 *
 * <p>Methods returning {@code void} are represented with {@link Unit} as their result type.
 * Future-backed operations are integrated into program evaluation and their returned future is
 * cancelled when the corresponding operation is cancelled.
 *
 * <h2>Programs and composition</h2>
 *
 * <p>{@link Program}{@code <S, E, T>} represents a computation that:
 * <ul>
 *   <li>uses a context of type {@code S};</li>
 *   <li>can fail with a typed error of type {@code E};</li>
 *   <li>produces a successful value of type {@code T}.</li>
 * </ul>
 *
 * <p>Programs can be created with the constructors and factories on {@link Program}, then
 * composed using the operations in {@link Combine}. The main composition operations are
 * {@code map}, {@code flatMap}, {@code andThen}, and {@code pipe}. {@code zip} combines the
 * successful results of several programs, while {@code traverse} and {@code chain} help compose
 * collections and sequences of computations. {@code traverse} calls its function when the program
 * is evaluated, with each value once the program of the previous one has finished.
 * {@code branch}, {@code when} and {@code unless} run programs depending on a condition.
 *
 * <p>A program can run inside another one that has a different context: {@code local} derives its
 * context from the current one, and {@code provide} gives it a fixed one. This way, each program
 * can require only the capabilities it uses.
 *
 * <p>Program construction is lazy. In particular, {@code suspend} defers the construction of
 * another program until evaluation, which is useful for recursive computations. Diesel evaluates
 * compositions with an explicit continuation stack, keeping deeply nested and suspended programs
 * stack-safe.
 *
 * <h2>Errors and outcomes</h2>
 *
 * <p>Typed failures and thrown exceptions are distinct. Operations such as {@code mapError} and
 * {@code flatMapError} transform typed failures, while {@code catchAll} recovers from exceptions.
 * {@code fold} and {@code foldMap} provide ways to handle both success and failure, and
 * {@code materialize} returns the {@link Result} as the value of the program.
 *
 * <p>Only typed failures are retried by {@code retry}. A {@code timeout} raises an exception when
 * it expires, so use {@code timeoutFail}, which fails with a typed error, to retry it.
 *
 * <p>{@link Outcome} describes how a program terminates: successfully, with a typed failure,
 * with an exception, or through cancellation. This information is available to exit handlers and
 * case-aware resource finalizers.
 *
 * <h2>Concurrency and fibers</h2>
 *
 * <p>{@link Concurrent} provides combinators for parallel execution and racing, including
 * {@code parZip}, {@code parAll}, {@code parSequence}, {@code parAny}, {@code either}, and
 * {@code race}. Unless an executor is supplied explicitly, concurrent combinators use a shared
 * executor backed by virtual threads.
 *
 * <p>{@code parTraverse} calls a function with each value of a collection and runs the resulting
 * programs in parallel. {@code parTraverseN} and {@code parSequenceN} limit how many of them run at
 * the same time.
 *
 * <p>A program that waits keeps its thread while it waits. With a bounded executor, programs that
 * wait for others running on the same executor can take all its threads and block forever.
 *
 * <p>{@code fork} starts a program asynchronously and returns a {@link Fiber}. A fiber can be
 * joined, cancelled, or polled for its current outcome. A program that runs in a fiber, like a
 * forked program, a branch of a parallel combinator, or a supervised program, owns the forks it
 * starts: when it finishes, for any reason, its forks that are still running are cancelled, and it
 * waits for their finalizers. A program evaluated directly with {@code eval}, not in a fiber,
 * doesn't: its forks have no parent and keep running after the evaluation ends, and so do forks
 * started from a finalizer or an uncancelable region. Use {@code forkDaemon}, or a
 * {@link Supervisor}, for work that must outlive the program that starts it.
 *
 * <p>Parallel combinators use structured cancellation. When a child fails, its siblings are
 * cancelled and their finalizers are allowed to finish before the combined computation
 * completes. Cancellation is cooperative; ordinary blocking or CPU-bound Java code is not
 * automatically interrupted.
 *
 * <h2>Supervised background work</h2>
 *
 * <p>{@link Supervisor} provides an explicit scope for background programs that may outlive the
 * computation that starts them. A supervisor is acquired as a {@link Resource}, and its release
 * stops new work and either cancels running programs or waits for them to finish, according to
 * its shutdown policy.
 *
 * <p>Supervised programs return fibers so callers can observe, join, or cancel their execution.
 * Their failures do not implicitly fail the supervisor or other supervised programs.
 *
 * <h2>Shared state and synchronization</h2>
 *
 * <p>{@link Ref} provides an atomic, thread-safe reference for coordinating access to immutable
 * values. Reads and updates are represented as programs and can be composed with other effects.
 *
 * <p>{@link Queue} provides a FIFO communication channel between concurrent programs. Queues can
 * be bounded or unbounded, support blocking and non-blocking operations, and can be closed.
 * {@link Semaphore} provides cancelable permit-based coordination and can be used to limit
 * concurrent access to a resource or operation.
 *
 * <p>{@link Deferred} holds a value that is set once and that other programs can wait for, a way
 * to signal between programs or hand a result from one to others. {@link CountDownLatch} lets
 * programs wait until a number of operations have completed, and {@link CyclicBarrier} lets a
 * fixed number of programs wait for each other, again and again.
 *
 * <h2>Resource management</h2>
 *
 * <p>{@link Resource} describes a lazy acquisition and release lifecycle. Resources can be
 * composed and used without manually pairing acquisition and cleanup. Each use acquires the
 * resource, and release runs after success, typed failure, exceptions, or cancellation.
 * Composed resources are released in reverse order of acquisition.
 *
 * <p>{@code Resource.makeCase} and {@code Resource.makeCaseFull} allow release actions to inspect
 * the final {@link Outcome}. Resources can also adapt {@link AutoCloseable} values and manage
 * background programs. For lower-level lifecycle management, programs provide bracket-style
 * acquisition, use, and release together with finalization operations.
 *
 * <p>Programs also provide finalization operations such as {@code ensuring}, {@code onCancel},
 * and {@code onExit}, as well as uncancelable and interruptible regions. Finalizers are protected
 * from cancellation so cleanup can complete.
 *
 * <h2>Layers: building the context with resources</h2>
 *
 * <p>Resources also build the context that programs need, like the layers of other effect systems.
 * A resource has its own context, so it can depend on the values of other resources:
 * {@code andThen} acquires the next resource with the value of this one as its context, and
 * releases it before this one. Like programs, a resource can derive its context from another one
 * with {@code local}, or get a fixed one with {@code provide}.
 *
 * <p>Independent resources are combined with {@code Combine.zip}, which acquires them one after
 * the other, or with {@code Concurrent.parZip}, which acquires them in parallel. In both cases they
 * are released in reverse order, and if one of them fails, the ones already acquired are released.
 * The context of an application is usually a record that implements the service interfaces its
 * programs require, built by zipping the resources of each service, and a program runs with it
 * through {@code use} and {@code provide}:
 * <pre>{@code
 * Resource<Config, Error, Context> context =
 *     zip(database.andThen(repository), httpClient, Context::new);
 * Program<Config, Error, T> runnable = context.use(program::provide);
 * }</pre>
 *
 * <p>Each use of a resource acquires it again. To share a value among several resources,
 * {@code flatMap} acquires it once, before the others, and {@code memoize} acquires it lazily,
 * at most once, the first time it's used, and releases it with the outer resource. The
 * {@code examples} directory includes a game whose context is built this way.
 *
 * <h2>Schedules and time</h2>
 *
 * <p>{@link Schedule} describes reusable policies for retrying or repeating computations.
 * Built-in policies include stopping ({@code stop}), infinite recurrence ({@code forever}), a
 * limited number of recurrences ({@code recurs}), a fixed delay ({@code spaced}), and exponential
 * backoff ({@code exponential}). Policies can be combined ({@code and}, {@code or}), constrained
 * by input predicates ({@code whileInput}, {@code untilInput}), jittered, and capped.
 * Programs and resources can use schedules to control retries and repetition.
 *
 * <p>{@link Delay} is an immutable non-negative time interval used by timing and scheduling
 * operations. {@link Clock} exposes wall-clock and monotonic time through the program context,
 * allowing time-dependent code to be tested with a supplied clock.
 *
 * <p>Time-dependent programs can also be tested without waiting, with virtual time. The
 * {@code TestClock} of the {@code diesel-test} artifact evaluates programs with a clock that moves
 * without waiting: their delays, like in {@code sleep}, {@code timeout}, {@code retry}, and
 * {@code repeat}, expire when the clock reaches them. Its {@code run} method moves the clock until
 * the program ends, so a retry with an hour between attempts finishes at once, and
 * {@code advance} moves it step by step, to check what happens in between. It's also a
 * {@link Clock.Service}, so the programs that read the time from their context see the same time:
 * <pre>{@code
 * var clock = TestClock.create();
 *
 * var result = clock.run(request.retry(3, Delay.ofHours(1)).timed());
 * }</pre>
 *
 * <p>Only the delays of the library are virtual: {@code Thread.sleep}, or waiting for something
 * external like a future completed by another library, isn't controlled by the clock. The
 * documentation of {@code TestClock} explains how to deal with them.
 *
 * <h2>Lazy sources</h2>
 *
 * <p>{@link Source} represents a lazy sequence of programs, similar to a stream. Sources can be
 * finite or infinite, and support transformations such as mapping, filtering, flat-mapping,
 * taking, dropping, zipping, and concatenation. Elements are evaluated only when a traversal is
 * run, and each traversal evaluates the source again.
 *
 * <p>Source consumers such as {@code toList}, {@code foldLeft}, {@code foldRight}, and
 * {@code headOption} produce programs. This allows source traversals to participate in ordinary
 * program composition, error handling, cancellation, timeouts, retries, and concurrency.
 *
 * <h2>Validation</h2>
 *
 * <p>{@link Validation} and {@link Validator} provide value validation with error accumulation.
 * Unlike fail-fast program composition, validation can collect errors from multiple independent
 * checks and report them together.
 *
 * <h2>Evaluation</h2>
 *
 * <p>Evaluate a program with {@link Program#eval(Object)} to obtain a {@link Result}, or use
 * {@link Program#evalOrElseThrow()} at a boundary where exception-based handling is appropriate.
 * The no-context evaluation methods are intended for programs that do not require a context.
 *
 * <p>{@link Program#evalAsync(Object)} evaluates a program without blocking the caller and returns
 * a {@link java.util.concurrent.Future}, which cancels the program when it's cancelled.
 * {@link Program#evalAsyncOutcome(Object, java.util.function.Consumer)} also calls a callback with
 * the {@link Outcome} when the program ends. Unlike with {@code eval}, the program runs in a fiber,
 * so it owns the forks it starts.
 *
 * <p>Diesel is under active development. New functionality may be added and APIs may evolve
 * between releases. The project README contains installation instructions and runnable examples;
 * the {@code examples} directory provides additional examples of the library's features.
 *
 * @see Program
 * @see Combine
 * @see Concurrent
 * @see Resource
 * @see Source
 * @see Supervisor
 * @see Schedule
 * @see Diesel
 */
@NullMarked
package com.github.tonivade.diesel;

import org.jspecify.annotations.NullMarked;
