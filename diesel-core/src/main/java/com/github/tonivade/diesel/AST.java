/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.pipe;
import static java.util.Objects.requireNonNull;

import com.github.tonivade.diesel.Frame.Region;
import com.github.tonivade.diesel.Program.Poll;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The nodes of a {@link Program}, run by the {@link Interpreter}. They are nested here to keep them
 * out of the public API and still usable from the other files of the package.
 */
final class AST {

  private AST() {}

  /**
   * Represents a computation that yields a pure result.
   *
   * @param result the result of the computation
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  record Pure<S, E, T>(Result<E, T> result) implements Program<S, E, T> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param result the result of the computation
     * @throws NullPointerException if any component is {@code null}
     */
    public Pure {
      requireNonNull(result);
    }
  }

  /**
   * Represents a computation that catches exceptions within the program.
   *
   * @param current the current program
   * @param recover the function used to recover from exceptions
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  record Catch<S, E, T>(
      Program<S, E, T> current,
      Function<? super Throwable, ? extends Program<S, E, T>> recover) implements Program<S, E, T> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param current the current program
     * @param recover the function used to recover from exceptions
     * @throws NullPointerException if any component is {@code null}
     */
    public Catch {
      requireNonNull(current);
      requireNonNull(recover);
    }

    @Override
    public final String toString() {
      return "Catch[current=%s, recover=...]".formatted(current);
    }
  }

  /**
   * Represents a computation that raises an exception.
   *
   * @param supplier the exception to be raised
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  record Raise<S, E, T>(Supplier<? extends Throwable> supplier) implements Program<S, E, T> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param supplier the exception to be raised
     * @throws NullPointerException if any component is {@code null}
     */
    public Raise {
      requireNonNull(supplier);
    }

    @Override
    public final String toString() {
      return "Raise[supplier=...]";
    }
  }

  /**
   * Represents a computation that continues with another program when the program succeeds, like
   * {@link #flatMap(Function)}. A failure goes on as it is.
   *
   * @param current the current program
   * @param next the function that creates the next program from the value
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the value of the program
   * @param <R> the type of the value of the next program
   */
  record FlatMap<S, E, T, R>(
      Program<S, E, T> current,
      Function<? super T, ? extends Program<S, E, R>> next) implements Program<S, E, R> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param current the current program
     * @param next the function that creates the next program from the value
     * @throws NullPointerException if any component is {@code null}
     */
    public FlatMap {
      requireNonNull(current);
      requireNonNull(next);
    }

    @Override
    public final String toString() {
      return "FlatMap[current=%s, next=...]".formatted(current);
    }
  }

  /**
   * Represents a computation that continues with another program when the program fails with an
   * error, like {@link #flatMapError(Function)}. A success goes on as it is.
   *
   * @param current the current program
   * @param next the function that creates the next program from the error
   * @param <S> the type of the state
   * @param <E> the type of the error of the program
   * @param <F> the type of the error of the next program
   * @param <T> the type of the value
   */
  record FlatMapError<S, E, F, T>(
      Program<S, E, T> current,
      Function<? super E, ? extends Program<S, F, T>> next) implements Program<S, F, T> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param current the current program
     * @param next the function that creates the next program from the error
     * @throws NullPointerException if any component is {@code null}
     */
    public FlatMapError {
      requireNonNull(current);
      requireNonNull(next);
    }

    @Override
    public final String toString() {
      return "FlatMapError[current=%s, next=...]".formatted(current);
    }
  }

  /**
   * Represents a computation that folds over the result of the program.
   *
   * @param current the current program
   * @param onFailure the function used to map the program in case of failure
   * @param onSuccess the function used to map the program in case of success
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <F> the type of the new error
   * @param <T> the type of the result
   * @param <R> the type of the new result
   */
  record FoldMap<S, E, F, T, R>(
      Program<S, E, T> current,
      Function<? super E, ? extends Program<S, F, R>> onFailure,
      Function<? super T, ? extends Program<S, F, R>> onSuccess) implements Program<S, F, R> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param current the current program
     * @param onFailure the function used to map the program in case of failure
     * @param onSuccess the function used to map the program in case of success
     * @throws NullPointerException if any component is {@code null}
     */
    public FoldMap {
      requireNonNull(current);
      requireNonNull(onFailure);
      requireNonNull(onSuccess);
    }

    @Override
    public final String toString() {
      return "FoldMap[current=%s, onFailure=..., onSuccess=...]".formatted(current);
    }
  }

  /**
   * Represents a computation that transforms the result of the program, its value or its error,
   * without running another program, like {@link #map(Function)} or {@link #mapError(Function)}.
   *
   * <p>An exception of the program isn't transformed: it goes on as it is.
   *
   * @param current the current program
   * @param transform the function used to transform the result of the program
   * @param <S> the type of the state
   * @param <E> the type of the error of the program
   * @param <F> the type of the error of the transformed result
   * @param <T> the type of the value of the program
   * @param <R> the type of the value of the transformed result
   */
  record Transformed<S, E, F, T, R>(
      Program<S, E, T> current,
      Function<? super Result<E, T>, ? extends Result<F, R>> transform) implements Program<S, F, R> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param current the current program
     * @param transform the function used to transform the result of the program
     * @throws NullPointerException if any component is {@code null}
     */
    public Transformed {
      requireNonNull(current);
      requireNonNull(transform);
    }

    @Override
    public final String toString() {
      return "Transformed[current=%s, transform=...]".formatted(current);
    }
  }

  /**
   * Represents an asynchronous computation within the program.
   *
   * @param callback the callback to be executed asynchronously
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  record Async<S, E, T>(
      BiConsumer<? super S, ? super CompletableFuture<Result<E, T>>> callback) implements Program<S, E, T> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param callback the callback to be executed asynchronously
     * @throws NullPointerException if any component is {@code null}
     */
    public Async {
      requireNonNull(callback);
    }

    @Override
    public final String toString() {
      return "Async[callback=...]";
    }
  }

  /**
   * Represents a computation that forks the execution of the program using the provided executor.
   *
   * @param current the current program
   * @param executor the executor used to execute the program in parallel
   * @param daemon whether the program isn't a child of the program that forks it
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  record Forked<S, E, T>(Program<S, E, T> current, Executor executor, boolean daemon) implements Program<S, E, Fiber<E, T>> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param current the current program
     * @param executor the executor used to execute the program in parallel
     * @throws NullPointerException if any component is {@code null}
     */
    public Forked {
      requireNonNull(current);
      requireNonNull(executor);
    }
  }

  /**
   * Represents an effectful computation that accesses a domain-specific language (DSL) using the provided function.
   *
   * @param mapper the function used to access the DSL computation
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  record Access<S, E, T>(Function<? super S, ? extends Program<S, E, T>> mapper) implements Program<S, E, T> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param mapper the function used to access the DSL computation
     * @throws NullPointerException if any component is {@code null}
     */
    public Access {
      requireNonNull(mapper);
    }

    @Override
    public final String toString() {
      return "Access[mapper=...]";
    }
  }

  /**
   * Represents a new program that describes a computation that suspends its execution.
   *
   * @param supplier the supplier of the program to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  record Suspend<S, E, T>(Supplier<? extends Program<S, E, T>> supplier) implements Program<S, E, T> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param supplier the supplier of the program to be executed
     * @throws NullPointerException if any component is {@code null}
     */
    public Suspend {
      requireNonNull(supplier);
    }

    @Override
    public final String toString() {
      return "Suspend[supplier=...]";
    }
  }

  /**
   * Represents a computation that runs a finalizer after the program, whether it succeeds, fails,
   * throws an exception or is cancelled. The finalizer can't be cancelled.
   *
   * @param current the current program
   * @param finalizer the function to generate a program to be executed as a finalizer
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  record Finalize<S, E, T>(
      Program<S, E, T> current,
      Function<? super Outcome<E, T>, ? extends Program<S, Void, ?>> finalizer) implements Program<S, E, T> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param current the current program
     * @param finalizer the function to generate a program to be executed as a finalizer
     * @throws NullPointerException if any component is {@code null}
     */
    public Finalize {
      requireNonNull(current);
      requireNonNull(finalizer);
    }
  }

  /**
   * Represents a memoized computation that caches the result of the program.
   *
   * <p>Concurrent evaluations are single-flight: the first one runs the program and the others wait
   * for its result, so the effect runs once. Only a success or a typed failure is cached; if the
   * running evaluation throws or is cancelled, nothing is cached and one of the waiting evaluations
   * runs the program again.
   *
   * <p>An evaluation that waits for itself, like a program that evaluates the same memoized
   * program recursively, waits forever.
   *
   * <p>A fatal error, like an {@link OutOfMemoryError} or a {@link StackOverflowError}, skips the
   * finalizers, see {@link Fatal}, but the running evaluation passes it to the waiting ones before
   * it leaves, so they fail with it too, and the next evaluation runs the program again.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  static final class Memoized<S, E, T> implements Program<S, E, T> {

    private sealed interface State<E, T> {}
    private record Idle<E, T>() implements State<E, T> {}
    // done completes with the result, or empty if the evaluation that runs the program gives up
    private record Running<E, T>(CompletableFuture<Optional<Result<E, T>>> done) implements State<E, T> {}
    private record Done<E, T>(Result<E, T> result) implements State<E, T> {}

    private static final Idle<?, ?> IDLE = new Idle<>();

    private final Program<S, E, T> current;
    private final AtomicReference<State<E, T>> state = new AtomicReference<>(idle());

    Memoized(Program<S, E, T> current) {
      this.current = requireNonNull(current);
    }

    /**
     * The program the interpreter runs in place of this one. When this evaluation runs the program
     * for the others, it marks its stack with {@code leader}, called if a fatal error leaves it.
     */
    Program<S, E, T> run(Consumer<Consumer<Throwable>> leader) {
      return Program.suspend(() -> {
        var observed = state.get();
        return switch (observed) {
          case null -> throw new IllegalStateException("this should not happen");
          case Done<E, T>(var result) -> Program.from(result);
          case Running<E, T>(var done) -> await(done, leader);
          case Idle<E, T> _ -> {
            var running = new Running<E, T>(new CompletableFuture<>());
            if (!state.compareAndSet(observed, running)) {
              // another evaluation claimed it first, look at the state again
              yield run(leader);
            }
            leader.accept(fatal -> abandon(running, fatal));
            yield lead(running);
          }
        };
      });
    }

    private Program<S, E, T> lead(Running<E, T> running) {
      return pipe(
          Program.<S, E, Result<E, T>>widen(current.materialize()),
          result -> pipe(
              Program.task(() -> {
                state.set(new Done<>(result));
                running.done().complete(Optional.of(result));
              }),
              _ -> Program.from(result)))
          // always runs, also on exception or cancellation. After a normal publish it does nothing
          .ensuring(Program.task(() -> {
            if (state.compareAndSet(running, idle())) {
              running.done().complete(Optional.empty());
            }
          }));
    }

    // a fatal error skips the finalizer of lead: the others fail with it, like when they wait for
    // a fork, and the next evaluation tries again
    private void abandon(Running<E, T> running, Throwable fatal) {
      if (state.compareAndSet(running, idle())) {
        running.done().completeExceptionally(fatal);
      }
    }

    private Program<S, E, T> await(
        CompletableFuture<Optional<Result<E, T>>> done, Consumer<Consumer<Throwable>> leader) {
      // the wait is cancelable, and a cancelled waiter doesn't affect the others: join doesn't
      // cancel the future
      return pipe(
          Program.join(done.thenApply(Result::success)),
          outcome -> outcome
              .map(result -> Program.<S, E, T>from(result))
              .orElseGet(() -> run(leader))); // the leader gave up: try again
    }

    @SuppressWarnings("unchecked")
    private static <E, T> Idle<E, T> idle() {
      return (Idle<E, T>) IDLE;
    }

    @Override
    public String toString() {
      return "Memoized[current=%s]".formatted(current);
    }
  }

  /**
   * Represents a computation that can't be cancelled, a cancellation requested while it runs
   * takes effect after it finishes.
   *
   * @param current the current program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  record Uncancelable<S, E, T>(Program<S, E, T> current) implements Program<S, E, T> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param current the current program
     * @throws NullPointerException if any component is {@code null}
     */
    public Uncancelable {
      requireNonNull(current);
    }
  }

  /**
   * Represents a computation that can't be cancelled, a cancellation requested while it runs
   * takes effect after it finishes.
   *
   * <p>The body function receives a {@link Poll} object that can be used to create a cancellable
   * region inside this uncancelable region.
   *
   * @param body body of the region that is uncancelable
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  record UncancelableWith<S, E, T>(Function<? super Poll, ? extends Program<S, E, T>> body) implements Program<S, E, T> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param body body of the region that is uncancelable
     * @throws NullPointerException if any component is {@code null}
     */
    public UncancelableWith {
      requireNonNull(body);
    }

    @Override
    public final String toString() {
      return "UncancelableWith[body=...]";
    }
  }

  /**
   * Represents a computation that can be cancelled inside an uncancelable region.
   *
   * @param current the current program
   * @param region the identifier of the cancellable region
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  record Polled<S, E, T>(Program<S, E, T> current, Region region) implements Program<S, E, T> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param current the current program
     * @param region the identifier of the cancellable region
     * @throws NullPointerException if any component is {@code null}
     */
    public Polled {
      requireNonNull(current);
      requireNonNull(region);
    }
  }

  /**
   * Represents a computation that runs another program with a different environment, like
   * {@link Program#local(Function)}. The environment of the enclosing program is restored when the
   * other program ends, whatever the way it ends.
   *
   * @param current the program that runs with the new environment
   * @param mapper the function that creates the new environment from the current one
   * @param <R> the type of the current environment
   * @param <S> the type of the new environment
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  record Local<R, S, E, T>(Program<S, E, T> current, Function<? super R, ? extends S> mapper)
      implements Program<R, E, T> {

    /**
     * Creates the program, rejecting null components.
     *
     * @param current the program that runs with the new environment
     * @param mapper the function that creates the new environment from the current one
     * @throws NullPointerException if any component is {@code null}
     */
    public Local {
      requireNonNull(current);
      requireNonNull(mapper);
    }
  }
}
