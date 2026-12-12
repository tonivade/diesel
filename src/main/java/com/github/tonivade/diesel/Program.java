/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.chain;
import static com.github.tonivade.diesel.Combine.delayed;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Combine.traverse;
import static com.github.tonivade.diesel.Fatal.sneakyThrow;
import static java.util.Objects.requireNonNull;
import static java.util.function.Function.identity;

import com.github.tonivade.diesel.Frame.Region;
import com.github.tonivade.diesel.function.CheckedRunnable;
import com.github.tonivade.diesel.function.CheckedSupplier;
import com.github.tonivade.purefun.Kind;

import java.time.Duration;
import java.util.Collection;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

/**
 * A {@code Program} represents a computation that can be executed in a specific context.
 * It is a functional programming construct that allows for the composition of computations
 * and error handling.
 *
 * @param <S> the type of the state
 * @param <E> the type of the error
 * @param <T> the type of the result
 * @see Concurrent
 * @see Combine
 */
public sealed interface Program<S, E, T> extends Kind<Program<S, E, ?>, T> {

  /**
   * A program that completes successfully with no meaningful value.
   */
  Program<?, ?, Unit> UNIT = from(Result.UNIT);

  /**
   * Converts a higher-kinded {@link Kind} value back into a {@code Program}.
   *
   * @param value the value to be converted
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return the same value as a {@code Program}
   */
  @SuppressWarnings("unchecked")
  static <S, E, T> Program<S, E, T> toProgram(Kind<Program<S, E, ?>, ? extends T> value) {
    return (Program<S, E, T>) value;
  }

  /**
   * Returns a program that represents a computation that yields no result.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a program representing a computation that yields no result
   */
  @SuppressWarnings("unchecked")
  static <S, E> Program<S, E, Unit> unit() {
    return (Program<S, E, Unit>) UNIT;
  }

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
   * finalizers, see {@link Fatal}, so if the running evaluation dies with one, the waiting and the
   * later evaluations wait forever too.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   */
  final class Memoized<S, E, T> implements Program<S, E, T> {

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

    /** The program the interpreter runs in place of this one. */
    Program<S, E, T> run() {
      return suspend(() -> {
        var observed = state.get();
        return switch (observed) {
          case null -> throw new IllegalStateException("this should not happen");
          case Done<E, T>(var result) -> from(result);
          case Running<E, T>(var done) -> await(done);
          case Idle<E, T> _ -> {
            var running = new Running<E, T>(new CompletableFuture<>());
            // if another evaluation claimed it first, look at the state again
            yield state.compareAndSet(observed, running) ? lead(running) : run();
          }
        };
      });
    }

    private Program<S, E, T> lead(Running<E, T> running) {
      return pipe(
          Program.<S, E, Result<E, T>>widen(current.materialize()),
          result -> pipe(
              task(() -> {
                state.set(new Done<>(result));
                running.done().complete(Optional.of(result));
              }),
              _ -> from(result)))
          // always runs, also on exception or cancellation. After a normal publish it does nothing
          .ensuring(task(() -> {
            if (state.compareAndSet(running, idle())) {
              running.done().complete(Optional.empty());
            }
          }));
    }

    private Program<S, E, T> await(CompletableFuture<Optional<Result<E, T>>> done) {
      // the wait is cancelable, and a cancelled waiter doesn't affect the others: join doesn't
      // cancel the future
      return pipe(
          join(done.thenApply(Result::success)),
          outcome -> outcome
              .map(result -> Program.<S, E, T>from(result))
              .orElseGet(this::run)); // the leader gave up: try again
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
   * Makes a program cancelable inside the uncancelable region it comes from, see
   * {@link Program#uncancelable(Function)}.
   */
  interface Poll {

    /**
     * Makes the given program cancelable.
     *
     * <p>If a cancellation was requested while the region was closed, the program doesn't start:
     * the cancellation takes effect before it. Once it finishes, the region is closed again.
     *
     * @param program the program to make cancelable
     * @param <S> the type of the state
     * @param <E> the type of the error
     * @param <T> the type of the result
     * @return a program that is cancelable even if it runs inside the region
     */
    <S, E, T> Program<S, E, T> apply(Program<S, E, T> program);
  }

  /**
   * Creates a new program that represents a computation that can be executed in a specific context.
   *
   * @param result the Result representing the computation
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the computation
   */
  static <S, E, T> Program<S, E, T> from(Result<E, T> result) {
    return new Pure<>(result);
  }

  /**
   * Creates a new program that represents a computation that can be executed in a specific context.
   *
   * @param either the Either representing the computation
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the computation
   */
  static <S, E, T> Program<S, E, T> from(Either<E, T> either) {
    return either.fold(Program::failure, Program::success);
  }

  /**
   * Creates a new program that represents a computation that can be executed in a specific context.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param validation the Validation representing the computation
   * @return a new program representing the computation
   */
  static <S, E> Program<S, E, Unit> from(Validation<E> validation) {
    return validation.fold(Program::unit, Program::failure);
  }

  /**
   * Creates a new program that will wait for the completion of a future.
   *
   * <p>If the program is cancelled, the original future is not cancelled.
   *
   * <p>It's meant for futures created outside the program, like the ones of an external API. A
   * program started with {@link #fork()} is joined with {@link Fiber#join()}.
   *
   * @param future the CompletableFuture representing the asynchronous computation
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program that will wait for the future
   */
  static <S, E, T> Program<S, E, T> join(CompletableFuture<? extends Result<E, T>> future) {
    return async((_, callback) -> completeWith(callback, future, identity()));
  }

  /**
   * Creates a new program that represents a successful computation with the given value.
   *
   * @param value the value of the successful computation
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing a successful computation
   */
  @SuppressWarnings("unchecked")
  static <S, E, T> Program<S, E, T> success(T value) {
    if (value == Unit.unit()) {
      return (Program<S, E, T>) unit();
    }
    return from(Result.success(value));
  }

  /**
   * Creates a new program that represents a failed computation with the given error.
   *
   * @param error the error of the failed computation
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing a failed computation
   */
  static <S, E, T> Program<S, E, T> failure(E error) {
    return from(Result.failure(error));
  }

  /**
   * Creates a function that maps a value to a succeeded program.
   *
   * @param mapper the function used to map the value
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the input value
   * @param <R> the type of the result
   * @return a function that maps a value to a succeeded program
   */
  static <S, E, T, R> Function<T, Program<S, E, R>> succeed(Function<T, R> mapper) {
    return mapper.andThen(Program::success);
  }

  /**
   * Creates a function that maps a value to a failed program.
   *
   * @param mapper the function used to map the value
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the input value
   * @param <R> the type of the result
   * @return a function that maps a value to a failed program
   */
  static <S, E, T, R> Function<T, Program<S, E, R>> fail(Function<T, E> mapper) {
    return mapper.andThen(Program::failure);
  }

  /**
   * Widens a program that can't fail with an error to any error type.
   *
   * <p>A program with {@code Void} as error type, like the ones returned by {@link #fold}, never
   * fails with an error, so it can be used where a program with any error type is expected.
   *
   * <p>It returns the same program, cast to the new error type, without adding any step. That's
   * safe only because a {@code Void} program has no error to carry: {@code Void} has no values, and
   * a failure can't hold {@code null}. A {@code Void} program that fails anyway, which can only
   * happen through an unchecked cast elsewhere, isn't detected here: its error reaches the code
   * that handles the new type, and fails there with a {@link ClassCastException}.
   *
   * @param program the program that can't fail with an error
   * @param <S> the type of the state
   * @param <E> the new type of the error
   * @param <T> the type of the result
   * @return the same computation with the new error type
   */
  @SuppressWarnings("unchecked")
  static <S, E, T> Program<S, E, T> widen(Program<S, Void, T> program) {
    return (Program<S, E, T>) program;
  }

  /**
   * Creates a program that returns a success with a valid validation result.
   *
   * @param <S> The state type of the Program
   * @param <E> The error type for validation failures
   * @return A Program representing a valid validation result
   */
  static <S, E> Program<S, Void, Validation<E>> valid() {
    return success(Validation.valid());
  }

  /**
   * Creates a program that returns a success with an invalid validation result.
   *
   * @param <S> The state type of the Program
   * @param <E> The error type for validation failures
   * @param error The error associated with the invalid validation
   * @return A Program representing an invalid validation result
   */
  static <S, E> Program<S, Void, Validation<E>> invalid(E error) {
    return success(Validation.invalid(error));
  }

  /**
   * Creates a new program that represents a computation that attempts to execute the given supplier.
   *
   * @param supplier the supplier of the value
   * @param <S> the type of the state
   * @param <T> the type of the result
   * @return a new program representing a computation that attempts to execute the supplier
   */
  static <S, T> Program<S, Throwable, T> attempt(CheckedSupplier<? extends T> supplier) {
    return suspend(() -> from(Result.attempt(supplier)));
  }

  /**
   * Creates a new program that represents a computation that raises an exception.
   *
   * @param throwable the exception to be raised
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing a computation that raises an exception
   */
  static <S, E, T> Program<S, E, T> raise(Supplier<? extends Throwable> throwable) {
    return new Raise<>(throwable);
  }

  /**
   * Creates a new program that represents a computation that supplies a value.
   *
   * @param supplier the supplier of the value
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing a computation that supplies a value
   */
  static <S, E, T> Program<S, E, T> supply(Supplier<? extends T> supplier) {
    return suspend(() -> success(supplier.get()));
  }

  /**
   * Creates a new program that represents a computation that suspends execution.
   *
   * <p>The supplier is only called when the program is evaluated. Use it to write recursive programs:
   * the recursion then runs on the interpreter's stack instead of the Java call stack.
   *
   * @param supplier the supplier of the program to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing a computation that suspends execution
   */
  static <S, E, T> Program<S, E, T> suspend(Supplier<? extends Program<S, E, T>> supplier) {
    return new Suspend<>(supplier);
  }

  /**
   * Creates a new program that represents a computation that executes a runnable.
   *
   * @param runnable the runnable to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a new program representing a computation that executes a runnable
   */
  static <S, E> Program<S, E, Unit> task(Runnable runnable) {
    return supply(() -> {
      runnable.run();
      return Unit.unit();
    });
  }

  /**
   * Creates a new program that represents an interruptible task, executed in the
   * {@link ForkJoinPool#commonPool()}. See {@link #interruptibleTask(Executor, CheckedRunnable)}.
   *
   * <p>The common pool suits CPU-intensive actions. An action that mostly blocks, like waiting for
   * I/O, holds a thread of the pool while it runs: pass an executor of its own, like one of
   * virtual threads.
   *
   * @param action the task to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a new program representing an interruptible task
   */
  static <S, E> Program<S, E, Unit> interruptibleTask(CheckedRunnable action) {
    return interruptibleTask(ForkJoinPool.commonPool(), action);
  }

  /**
   * Creates a new program that represents an interruptible task: when the program is cancelled,
   * the thread running the action is interrupted. A blocking call in the action, like
   * {@link Thread#sleep} or {@link Object#wait}, then throws {@link InterruptedException}, and a
   * loop can check {@code Thread.currentThread().isInterrupted()} to stop.
   *
   * <p>The cancellation waits for the action to return, so the finalizers of the program, like the
   * release of a {@code bracket} or an {@code ensuring}, run after it. An action that ignores the
   * interrupt delays the cancellation until it finishes.
   *
   * @param executor executor that will execute the action
   * @param action the task to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a new program representing an interruptible task
   */
  static <S, E> Program<S, E, Unit> interruptibleTask(Executor executor, CheckedRunnable action) {
    return asyncCancelable((_, callback) -> {
      var claimed = new AtomicBoolean();
      var finished = new CompletableFuture<Unit>();
      // a FutureTask interrupts the thread that runs it on cancel(true), whatever the executor: the
      // tasks of ForkJoinPool.submit don't when submitted from inside the pool, like from a fork
      var future = new FutureTask<Unit>(() -> {
        if (claimed.compareAndSet(false, true)) {
          try {
            action.run();
            callback.complete(Result.unit());
          } catch (Throwable error) {
            // a fatal error too: the waiting program rethrows it, and the FutureTask would swallow it
            callback.completeExceptionally(error);
          } finally {
            finished.complete(Unit.unit());
          }
        }
      }, null);
      executor.execute(future);
      return task(() -> {
        var started = !claimed.compareAndSet(false, true);
        future.cancel(true);
        if (started) {
          // wait for the task to finish
          finished.join();
        }
      });
    });
  }

  /**
   * Creates a new program that represents an asynchronous computation.
   *
   * <p>If the program is cancelled while it waits, it stops waiting, but the asynchronous operation
   * keeps running. Use {@link #asyncCancelable(BiFunction)} to stop the operation too.
   *
   * @param callback the callback to be executed asynchronously
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing an asynchronous computation
   */
  static <S, E, T> Program<S, E, T> async(
      BiConsumer<? super S, ? super CompletableFuture<Result<E, T>>> callback) {
    return new Async<>(callback);
  }

  /**
   * Creates a new program that represents an asynchronous computation that can be cancelled.
   *
   * <p>The register function starts the asynchronous operation, completes the future when it
   * finishes, and returns a canceler: a program that stops the operation. If the program is
   * cancelled while it waits for the operation, the canceler runs before the cancellation goes on,
   * and it can't be cancelled itself. It doesn't run when the operation completes, nor when the
   * program runs in an uncancelable region, which waits for the operation to finish instead. Like
   * any finalizer, the canceler can't fail with an error.
   *
   * <p>Use it when cancelling the program has to stop the operation too, like a scheduled task or a
   * request to an external system. With {@link #async(BiConsumer)} the program stops waiting, but
   * the operation keeps running.
   *
   * <p>If {@code register} throws, the program fails with that exception and no canceler is
   * installed: if the operation was already started, {@code register} has to stop it before
   * throwing. {@code register} must not return {@code null}.
   *
   * @param register the function that starts the operation and returns the canceler
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing a cancelable asynchronous computation
   */
  static <S, E, T> Program<S, E, T> asyncCancelable(
      BiFunction<? super S, ? super CompletableFuture<Result<E, T>>, ? extends Program<S, Void, Unit>> register) {
    // accessProgram defers all this to evaluation time: the operation has to start when the program
    // runs, not when it's built, with the state of that evaluation, and once per evaluation, so
    // each one has its own future and canceler. suspend would defer it too, but without the state.
    // The canceler is installed in the step right after the operation starts: installing an
    // onCancel never stops for a cancellation, so a started operation always has its canceler
    return accessProgram(state -> {
      var future = new CompletableFuture<Result<E, T>>();
      var canceler = register.apply(state, future);
      return Combine.onCancel(join(future), canceler);
    });
  }

  /**
   * Creates a program that runs in an uncancelable region, giving the body a {@link Poll} to make
   * parts of it cancelable again.
   *
   * <p>Everything the body does is uncancelable, like with {@link #uncancelable()}, except the
   * programs wrapped with {@link Poll#apply(Program)}: a cancellation requested while the region
   * runs is deferred until the body reaches one of them, and takes effect there, before it starts.
   * Use it for operations that have to acquire something and then wait for it, like taking an
   * element out of a queue: the element is taken in the closed part, so it can't be lost, and only
   * the wait is cancelable.
   *
   * <pre>{@code
   * Program<S, E, A> take = Program.uncancelable(poll ->
   *     pipe(
   *         acquire(),
   *         resource -> poll.apply(waitFor(resource))));
   * }</pre>
   *
   * <p>Keep in mind that:
   * <ul>
   *   <li>A {@code poll} only opens the region it comes from. Inside a nested {@code uncancelable},
   *   or inside a finalizer, a {@code poll} of an outer region doesn't make anything cancelable.</li>
   *   <li>Once the polled program finishes, whether it succeeds, fails or throws, the region is
   *   closed again.</li>
   *   <li>The finalizers installed inside a polled program, like {@link #ensuring(Program)} or
   *   {@link #onCancel(Program)}, run if it is cancelled. So do the ones placed in the closed part,
   *   around the {@code poll}, like the release of {@code bracketCase}: the cancellation of the
   *   polled program unwinds through them, and they see it as {@link Outcome.Canceled}.</li>
   *   <li>A {@code poll} used outside of the region it comes from, or in a program that isn't in
   *   any uncancelable region, does nothing.</li>
   *   <li>As with {@link #uncancelable()}, the concurrent combinators, like {@code parZip} or
   *   {@link #timeout(Delay)}, wait for the closed part to finish before they complete. If the
   *   body finishes successfully, {@code timeout} returns its result even when it expired
   *   meanwhile.</li>
   * </ul>
   *
   * @param body the function that receives the {@link Poll} and returns the program to run
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the computation, uncancelable except for the polled parts
   */
  static <S, E, T> Program<S, E, T> uncancelable(Function<? super Poll, ? extends Program<S, E, T>> body) {
    return new UncancelableWith<>(body);
  }

  /**
   * Creates a program that never completes.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a program that never completes
   */
  static <S, E, T> Program<S, E, T> never() {
    return async((_, _) -> {});
  }

  /**
   * Creates a new program that represents an effectful computation that accesses a domain-specific language (DSL)
   * using the provided consumer.
   *
   * @param consumer the consumer used to access the DSL computation
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a new program representing a DSL access
   */
  static <S, E> Program<S, E, Unit> inspect(Consumer<? super S> consumer) {
    return accessResult(state -> {
      consumer.accept(state);
      return Result.unit();
    });
  }

  /**
   * Creates a new program that represents an effectful computation that accesses a domain-specific language (DSL)
   * using the provided function.
   *
   * @param mapper the function used to access the DSL computation
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing a DSL access
   */
  static <S, E, T> Program<S, E, T> access(Function<? super S, ? extends T> mapper) {
    return accessResult(mapper.andThen(Result::success));
  }

  /**
   * Creates a new program that represents an effectful computation that accesses a domain-specific language (DSL)
   * using the provided function that returns a Result.
   *
   * @param mapper the function used to access the DSL computation
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing a DSL access
   */
  static <S, E, T> Program<S, E, T> accessResult(Function<? super S, ? extends Result<E, T>> mapper) {
    return accessProgram(mapper.andThen(Program::from));
  }

  /**
   * Creates a new program that represents a domain-specific language (DSL) access.
   *
   * @param mapper the function used to access the DSL computation
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing a DSL access
   */
  static <S, E, T> Program<S, E, T> accessProgram(Function<? super S, ? extends Program<S, E, T>> mapper) {
    return new Access<>(mapper);
  }

  /**
   * Creates a new program that represents an effectful computation that accesses a domain-specific language (DSL)
   * using the provided function.
   *
   * <p>When the program is cancelled, the future returned by the mapper is cancelled too, so a
   * future that aborts its work on cancel, like the one of {@code HttpClient.sendAsync}, stops it.
   * A function that returns a future shared with others, like a cached one, must return a copy of
   * it with {@link CompletableFuture#copy()}, or the cancellation would reach every one using it.
   *
   * @param mapper the function used to access the DSL computation
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing a DSL access
   */
  static <S, E, T> Program<S, E, T> accessFuture(Function<? super S, ? extends CompletableFuture<T>> mapper) {
    return asyncCancelable((state, callback) -> {
      var future = mapper.apply(state);
      completeWith(callback, future, Result::success);
      return task(() -> future.cancel(true));
    });
  }

  /**
   * Creates a new program that represents an effectful computation that accesses a domain-specific language (DSL)
   * using the provided function.
   *
   * <p>When the program is cancelled, the future returned by the mapper is cancelled too, so a
   * future that aborts its work on cancel, like the one of {@code HttpClient.sendAsync}, stops it.
   * A function that returns a future shared with others, like a cached one, must return a copy of
   * it with {@link CompletableFuture#copy()}, or the cancellation would reach every one using it.
   *
   * @param mapper the function used to access the DSL computation
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing a DSL access
   */
  static <S, E, T> Program<S, E, T> accessFutureResult(
      Function<? super S, ? extends CompletableFuture<? extends Result<E, T>>> mapper) {
    return asyncCancelable((state, callback) -> {
      var future = mapper.apply(state);
      completeWith(callback, future, identity());
      return task(() -> future.cancel(true));
    });
  }

  /**
   * Evaluates all the given programs using the provided state.
   *
   * @param state the state used to evaluate the programs
   * @param programs the programs to be evaluated
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return the result of evaluating all the programs
   */
  static <S, E, T> Result<E, Collection<T>> evalAll(
      @Nullable S state, Collection<Program<S, E, T>> programs) {
    return Result.traverse(programs, p -> p.eval(state));
  }

  /**
   * Evaluates the program without any state and returns the result, throwing an exception if the program fails.
   *
   * @return the result of evaluating thr program
   */
  default T evalOrElseThrow() {
    return evalOrElseThrow(e -> {
      if (e instanceof Throwable throwable) {
        return sneakyThrow(throwable);
      }
      return sneakyThrow(new NoSuchElementException());
    });
  }

  /**
   * Evaluates the program without any state and returns the result, throwing an exception mapped from the error if
   * the program fails.
   *
   * @param mapper the function used to map the error to an exception
   * @return the result of evaluating the program
   */
  default T evalOrElseThrow(Function<? super E, ? extends Throwable> mapper) {
    return eval().getOrElseThrow(mapper);
  }

  /**
   * Evaluates the program without any state and return the result.
   *
   * @return the result of the evaluation
   */
  default Result<E, T> eval() {
    return eval(null);
  }

  /**
   * Evaluates the program using the provided state.
   *
   * @param state the state used to evaluate the program
   * @return the result of the evaluation
   */
  default Result<E, T> eval(@Nullable S state) {
    return Interpreter.run(this, state, CancelToken.current());
  }

  /**
   * Evaluates the program asynchronously in the default executor, without state, and returns a
   * future of its result.
   *
   * <p>See {@link #evalAsync(Object, Executor)} for how the future completes, how the program is
   * cancelled, and what happens with the programs it forks.
   *
   * @return a future of the result of the program
   */
  default Future<Result<E, T>> evalAsync() {
    return evalAsync(null);
  }

  /**
   * Evaluates the program asynchronously in the default executor, with the given state, and
   * returns a future of its result.
   *
   * <p>See {@link #evalAsync(Object, Executor)} for how the future completes, how the program is
   * cancelled, and what happens with the programs it forks.
   *
   * @param state the state used to evaluate the program
   * @return a future of the result of the program
   */
  default Future<Result<E, T>> evalAsync(@Nullable S state) {
    return evalAsync(state, Concurrent.DEFAULT_EXECUTOR);
  }

  /**
   * Evaluates the program asynchronously in the given executor, with the given state, and returns
   * a future of its result.
   *
   * <p>A typed failure is a result like any other: {@link Future#get()} returns it, as a failed
   * {@link Result}. An exception thrown by the program, even a {@link CancellationException}, is
   * thrown by {@code get} inside an {@link ExecutionException}, and so is the exception of an
   * executor that refuses to run the program, like a
   * {@link java.util.concurrent.RejectedExecutionException}. If the program was cancelled,
   * {@code get} throws a {@link CancellationException}.
   *
   * <p>The program runs like a forked program with no parent: it isn't linked to the program that
   * calls this method, if any, so cancelling that program doesn't cancel this evaluation. And it
   * owns the programs it forks: when it finishes, for any reason, the ones still running are
   * cancelled, and the future completes only once they have stopped and run their finalizers.
   * That's unlike {@link #eval(Object)}, whose forks have no parent and keep running after it
   * returns.
   *
   * <p>To be notified when the program ends, instead of waiting for it, see
   * {@link #evalAsyncOutcome(Object, Executor, Consumer)}.
   *
   * <p>{@link Future#cancel(boolean) cancel} cancels the program and waits until it has stopped
   * and run its finalizers, so when it returns, the future is done. The cancellation is
   * cooperative: the program stops at its next step, so a blocking call that is running finishes
   * first, and the wait can't be interrupted. {@code cancel} returns {@code false} if the program
   * had already ended, or if it ended before it observed the cancellation; then the future keeps
   * its result. If it's called several times while the program is running, every call returns
   * {@code true}. The argument {@code mayInterruptIfRunning} is ignored: use
   * {@link #interruptibleTask} for a blocking task that must be interrupted.
   *
   * <p>There is one exception to the wait: if {@code cancel} is called from the program itself,
   * like from one of its forks or finalizers, it returns {@code true} without waiting, because the
   * program can't stop until the caller does. Then the future can still be running when it
   * returns. Called from another program, even one that is being cancelled, it waits.
   *
   * <p>{@link Future#get(long, java.util.concurrent.TimeUnit) get} with a timeout stops waiting,
   * not the program: it keeps running. To limit how long the program runs, use
   * {@link #timeout(Delay)} instead.
   *
   * @param state the state used to evaluate the program
   * @param executor the executor used to run the program
   * @return a future of the result of the program
   */
  default Future<Result<E, T>> evalAsync(@Nullable S state, Executor executor) {
    return new EvalFuture<>(Interpreter.runAsync(this, state, executor));
  }

  /**
   * Evaluates the program asynchronously in the default executor, without state, and calls the
   * callback with its outcome when it ends.
   *
   * <p>See {@link #evalAsyncOutcome(Object, Executor, Consumer)}.
   *
   * @param callback the callback that receives the outcome of the program
   * @return a future of the result of the program, to wait for it or cancel it
   */
  default Future<Result<E, T>> evalAsyncOutcome(Consumer<? super Outcome<E, T>> callback) {
    return evalAsyncOutcome(null, callback);
  }

  /**
   * Evaluates the program asynchronously in the default executor, with the given state, and
   * calls the callback with its outcome when it ends.
   *
   * <p>See {@link #evalAsyncOutcome(Object, Executor, Consumer)}.
   *
   * @param state the state used to evaluate the program
   * @param callback the callback that receives the outcome of the program
   * @return a future of the result of the program, to wait for it or cancel it
   */
  default Future<Result<E, T>> evalAsyncOutcome(
      @Nullable S state, Consumer<? super Outcome<E, T>> callback) {
    return evalAsyncOutcome(state, Concurrent.DEFAULT_EXECUTOR, callback);
  }

  /**
   * Evaluates the program asynchronously in the given executor, with the given state, and calls
   * the callback with its outcome when it ends, so the caller doesn't need to block a thread
   * waiting for it.
   *
   * <p>The program runs, and the returned future behaves, like with
   * {@link #evalAsync(Object, Executor)}. The {@link Outcome} tells how the program ended: with a
   * value, a typed failure, an exception, or cancelled. A {@link CancellationException} thrown by
   * the program is an exception, not a cancellation. An executor that refuses to run the program
   * ends it with the exception it throws, and so does a fatal error, like a
   * {@link StackOverflowError}, which is also thrown in the thread where it happened.
   *
   * <p>The callback is called once, when the program has ended and the programs it forked have
   * stopped and run their finalizers. It's called in the thread of the executor where the program
   * ended, so it must not block it for long, with two exceptions where it runs in another thread,
   * before the call that ends the program returns: if the executor refuses to run the program, in
   * the thread that calls this method; and if the program is cancelled before it starts, in the
   * thread that cancels it. An exception thrown by the callback doesn't change the outcome: it's
   * passed to the uncaught exception handler of the thread.
   *
   * <p>The returned future doesn't wait for the callback: {@link Future#get() get} and
   * {@link Future#cancel(boolean) cancel} can return while the callback is still running, or
   * before it has been called, so they can't be used to know that it has finished.
   *
   * @param state the state used to evaluate the program
   * @param executor the executor used to run the program
   * @param callback the callback that receives the outcome of the program
   * @return a future of the result of the program, to wait for it or cancel it
   */
  default Future<Result<E, T>> evalAsyncOutcome(
      @Nullable S state, Executor executor, Consumer<? super Outcome<E, T>> callback) {
    requireNonNull(callback);
    return new EvalFuture<>(Interpreter.runAsync(
        this, state, executor, future -> EvalFuture.notifyOnComplete(future, callback)));
  }

  /**
   * Maps the program to a new program using the provided mapper function.
   *
   * @param mapper the function used to map the program
   * @param <R> the type of the new program
   * @return a new program representing the mapped computation
   */
  default <R> Program<S, E, R> map(Function<? super T, ? extends R> mapper) {
    return transform(result -> result.map(mapper));
  }

  /**
   * Maps the program to a new program using the provided mapper function for errors.
   *
   * @param mapper the function used to map the program
   * @param <F> the type of the new program
   * @return a new program representing the mapped computation
   */
  default <F> Program<S, F, T> mapError(Function<? super E, ? extends F> mapper) {
    return transform(result -> result.mapError(mapper));
  }

  /**
   * Maps the program to a new program using the provided mapper functions for success and failure.
   *
   * @param mapFailure the function used to map the program in case of failure
   * @param mapSuccess the function used to map the program in case of success
   * @param <F> the type of the new program in case of failure
   * @param <R> the type of the new program in case of success
   * @return a new program representing the mapped computation
   */
  default <R, F> Program<S, F, R> bimap(
      Function<? super E, ? extends F> mapFailure, Function<? super T, ? extends R> mapSuccess) {
    return transform(result -> result.bimap(mapFailure, mapSuccess));
  }

  /**
   * Chains the program with the next program using the provided next program.
   *
   * @param next the next program to be executed
   * @param <R> the type of the new program
   * @return a new program representing the chained computation
   */
  default <R> Program<S, E, R> andThen(Program<S, E, R> next) {
    return flatMap(_ -> next);
  }

  /**
   * It just discard the result of the computation
   *
   * @return the program with the result discarded
   */
  default Program<S, E, Unit> discard() {
    return transform(result -> result.flatMap(_ -> Result.unit()));
  }

  /**
   * Runs a plain Java side effect with the successful value, without modifying it.
   *
   * <p><b>The consumer is not a program</b>: if it returns a {@code Program}, for example
   * {@code peek(v -> Logger.info("..."))}, that program is created and discarded, so its effects
   * never run. Use {@link #tap(Function)} for effects described as programs.
   *
   * @param insert the side effect to run with the value
   * @return a program that runs the side effect and keeps the value
   */
  default Program<S, E, T> peek(Consumer<? super T> insert) {
    return transform(
        result -> result.map(value -> {
          insert.accept(value);
          return value;
        }));
  }

  /**
   * Runs a plain Java side effect with the error, without modifying it.
   *
   * <p>Like {@link #peek(Consumer)}, the consumer is not a program: use
   * {@link #tapError(Function)} for effects described as programs.
   *
   * @param insert the side effect to run with the error
   * @return a program that runs the side effect and keeps the error
   */
  default Program<S, E, T> peekError(Consumer<? super E> insert) {
    return transform(
        result -> result.mapError(error -> {
          insert.accept(error);
          return error;
        }));
  }

  /**
   * Evaluates the program returned by {@code effect} with the successful value, discards its
   * result and keeps the original value.
   *
   * <p>If the effect fails with an error, or throws, that failure replaces the result.
   *
   * @param effect the function that creates the program to run with the value
   * @return a program that runs the effect and keeps the value
   */
  default Program<S, E, T> tap(Function<? super T, ? extends Program<S, E, ?>> effect) {
    return flatMap(value -> effect.apply(value).andThen(success(value)));
  }

  /**
   * Evaluates the program returned by {@code effect} with the error, discards its result and
   * keeps the original error.
   *
   * <p>If the effect itself fails with an error, or throws, that failure replaces the original.
   *
   * @param effect the function that creates the program to run with the error
   * @return a program that runs the effect and keeps the error
   */
  default Program<S, E, T> tapError(Function<? super E, ? extends Program<S, E, ?>> effect) {
    return flatMapError(error -> effect.apply(error).andThen(failure(error)));
  }

  /**
   * Maps the program to a new program using the provided function.
   *
   * @param next the function used to map the program
   * @param <R> the type of the new program
   * @return a new program representing the mapped computation
   */
  default <R> Program<S, E, R> flatMap(Function<? super T, ? extends Program<S, E, R>> next) {
    return new FlatMap<>(this, next);
  }

  /**
   * Maps the program to a new program using the provided function for errors.
   *
   * <p>Only an error of the program is handled: an exception is propagated as it is, use
   * {@link #catchAll(Function)} to recover from it.
   *
   * @param next the function used to map the program
   * @param <F> the type of the new program
   * @return a new program representing the mapped computation
   */
  default <F> Program<S, F, T> flatMapError(Function<? super E, ? extends Program<S, F, T>> next) {
    return new FlatMapError<>(this, next);
  }

  /**
   * Catches all exceptions thrown during the execution of the program and recovers using the provided function.
   *
   * @param recover the function used to recover from exceptions
   * @return a new program representing the computation with exception handling
   */
  default Program<S, E, T> catchAll(Function<? super Throwable, ? extends Program<S, E, T>> recover) {
    return new Catch<>(this, recover);
  }

  /**
   * Maps the program to a new program using the provided functions for success and failure.
   *
   * <p>Only an error of the program is handled: an exception is propagated as it is, use
   * {@link #catchAll(Function)} to recover from it.
   *
   * @param onFailure the function used to map the program in case of failure
   * @param onSuccess the function used to map the program in case of success
   * @param <F> the type of the new program in case of failure
   * @param <R> the type of the new program in case of success
   * @return a new program representing the mapped computation
   */
  default <F, R> Program<S, F, R> foldMap(
      Function<? super E, ? extends Program<S, F, R>> onFailure,
      Function<? super T, ? extends Program<S, F, R>> onSuccess) {
    return new FoldMap<>(this, onFailure, onSuccess);
  }

  /**
   * Maps the program to a new program using the provided functions for success and failure.
   *
   * @param onFailure the function used to map the program in case of failure
   * @param onSuccess the function used to map the program in case of success
   * @param <R> the type of the new program in case of success
   * @return a new program representing the mapped computation
   */
  default <R> Program<S, Void, R> fold(
      Function<? super E, ? extends R> onFailure,
      Function<? super T, ? extends R> onSuccess) {
    return transform(
        result -> result.fold(onFailure.andThen(Result::success), onSuccess.andThen(Result::success)));
  }

  /**
   * Measures the time taken to execute the program, using the system monotonic clock.
   *
   * @return a program that yields the result with the elapsed time
   */
  default Program<S, E, ElapsedTime<T>> timed() {
    return timed(supply(System::nanoTime));
  }

  /**
   * Measures the time taken to execute the program, preserving its result
   * (including typed failures) as a Result.
   *
   * @return a program that yields the elapsed time and the original result
   */
  default Program<S, Void, ElapsedTime<Result<E, T>>> timedResult() {
    return timedResult(supply(System::nanoTime));
  }

  /**
   * Measures the time taken to execute the program, reading the time from the given program.
   *
   * <p>The program must return a monotonic time in nanoseconds, like {@code System.nanoTime()}:
   * only the difference between two readings is used. It's read before and after this program.
   * If this program fails or throws, no elapsed time is produced.
   *
   * @param nanoTime a program that returns the current monotonic time in nanoseconds
   * @return a program that yields the result with the elapsed time
   */
  default Program<S, E, ElapsedTime<T>> timed(Program<S, E, Long> nanoTime) {
    return pipe(
        nanoTime,
        start -> flatMap(value -> chain(nanoTime, end -> elapsedTime(start, end, value))));
  }

  /**
   * Measures the time taken to execute the program, preserving its result
   * (including typed failures) as a Result.
   *
   * <p>The program used to read the clock must not fail with a typed error.
   * If reading the clock throws or is cancelled, no elapsed time is produced.
   *
   * @param nanoTime a program that returns the current monotonic time in nanoseconds
   * @return a program that yields the elapsed time and the original result
   */
  default Program<S, Void, ElapsedTime<Result<E, T>>> timedResult(Program<S, Void, Long> nanoTime) {
    return pipe(
        nanoTime,
        start -> pipe(
            materialize(),
            result -> chain(nanoTime, end -> elapsedTime(start, end, result))));
  }

  /**
   * Retries the program a specified number of times in case of failure.
   *
   * @param retries the number of retries
   * @return a new program representing the computation with retries
   */
  default Program<S, E, T> retry(int retries) {
    return retry(Schedule.recurs(retries));
  }

  /**
   * Retries this program while the given predicate matches the error produced
   * by its execution.
   *
   * <p>The predicate is evaluated only when the program fails with an error.
   * If it returns {@code true}, the program is executed again. Otherwise, the
   * error is propagated.
   *
   * @param condition the condition that determines whether the program should
   *                  be retried
   * @return a program that retries while the predicate matches the error
   * @throws NullPointerException if condition is {@code null}
   */
  default Program<S, E, T> retryWhile(Predicate<? super E> condition) {
    return retry(Schedule.<S, E>forever().whileInput(condition));
  }

  /**
   * Retries this program until the given predicate matches the error produced
   * by its execution.
   *
   * <p>The predicate is evaluated only when the program fails with an error.
   * If it returns {@code true}, the error is propagated. Otherwise, the program
   * is executed again.
   *
   * @param condition the condition that causes retries to stop
   * @return a program that retries until the predicate matches the error
   * @throws NullPointerException if condition is {@code null}
   */
  default Program<S, E, T> retryUntil(Predicate<? super E> condition) {
    return retry(Schedule.<S, E>forever().untilInput(condition));
  }

  /**
   * Retries the program a specified number of times with a delay in case of failure.
   *
   * @param retries the number of retries
   * @param delay the delay between retries
   * @return a new program representing the computation with retries and delay
   */
  default Program<S, E, T> retry(int retries, Delay delay) {
    return retry(Schedule.<S, E>spaced(delay).and(Schedule.recurs(retries)));
  }

  /**
   * Retries the program a specified number of times depending on the schedule policy
   *
   * @param schedule the schedule policy to apply
   * @return a new program representing the computation with retries and delay
   */
  default Program<S, E, T> retry(Schedule<S, E> schedule) {
    return flatMapError(error ->
      pipe(
        widen(schedule.next(error)),
        decision -> decision.fold(
          () -> failure(error),
          (delay, next) -> delayed(delay, retry(next)))
      )
    );
  }

  /**
   * Repeats the program a specified number of times.
   *
   * @param times the number of times to repeat
   * @return a new program representing the computation repeated
   */
  default Program<S, E, T> repeat(int times) {
    return repeat(Schedule.recurs(times));
  }

  /**
   * Repeats this program while the given predicate matches its successful
   * result.
   *
   * <p>The predicate is evaluated only when the program completes successfully.
   * If it returns {@code true}, the program is executed again. Otherwise, the
   * result is returned.
   *
   * @param condition the condition that determines whether the program should
   *                  be repeated
   * @return a program that repeats while the predicate matches the result
   * @throws NullPointerException if condition is {@code null}
   */
  default Program<S, E, T> repeatWhile(Predicate<? super T> condition) {
    return repeat(Schedule.<S, T>forever().whileInput(condition));
  }

  /**
   * Repeats this program until the given predicate matches its successful
   * result.
   *
   * <p>The predicate is evaluated only when the program completes successfully.
   * If it returns {@code true}, the result is returned. Otherwise, the program
   * is executed again.
   *
   * @param condition the condition that causes repetitions to stop
   * @return a program that repeats until the predicate matches the result
   * @throws NullPointerException if condition is {@code null}
   */
  default Program<S, E, T> repeatUntil(Predicate<? super T> condition) {
    return repeat(Schedule.<S, T>forever().untilInput(condition));
  }

  /**
   * Repeats the program a specified number of times with a delay.
   *
   * @param times the number of times to repeat
   * @param delay the delay between repetitions
   * @return a new program representing the computation repeated with delay
   */
  default Program<S, E, T> repeat(int times, Delay delay) {
    return repeat(Schedule.<S, T>spaced(delay).and(Schedule.recurs(times)));
  }

  /**
   * Repeats the program a specified number of times depending on the schedule policy
   *
   * @param schedule the schedule policy to apply
   * @return a new program representing the computation repeated
   */
  default Program<S, E, T> repeat(Schedule<S, T> schedule) {
    return flatMap(value ->
      pipe(
        widen(schedule.next(value)),
        decision -> decision.fold(
          () -> success(value),
          (delay, next) -> delayed(delay, repeat(next)))
      )
    );
  }

  /**
   * Forks the program to be executed asynchronously in a virtual thread.
   *
   * <p>The returned {@link Fiber} can be joined, cancelled or polled. Cancelling it cancels the
   * program: it stops at its next step and runs its finalizers.
   *
   * <p>If the program that forks it runs in a fiber, like a forked program, a branch of a
   * concurrent combinator such as {@code parZip}, or a supervised program, the forked program is
   * its child, and it doesn't outlive it: when that program ends, however it ends, the forked
   * program is cancelled if it's still running, and that program only completes once the forked
   * program has stopped and run its finalizers. To keep its result, join it before.
   *
   * <p>Otherwise, the forked program has no parent: it isn't cancelled with the program that forks
   * it, nobody waits for it, and it keeps running until it finishes or its fiber is cancelled. That
   * is the case of a program forked:
   * <ul>
   *   <li>by a program evaluated directly, not in a fiber, like with {@code eval} called from the
   *   main method;</li>
   *   <li>in an uncancelable region, like a finalizer.</li>
   * </ul>
   *
   * <p>A child that doesn't stop right away when it's cancelled delays the program that forked it:
   * with one running a blocking task, it waits until the task returns (use
   * {@link #interruptibleTask} to stop it), and one that runs forever inside {@code uncancelable}
   * keeps it from completing.
   *
   * <p>A fiber that escapes the program that forked it, like one returned as its result, is
   * cancelled when that program ends, unless it has no parent. Even if it has already finished,
   * it ends as cancelled if it's still running its finalizers then, and its result is lost. Use
   * {@link #forkDaemon()} or a {@link Supervisor} for a program that must outlive the one that
   * forks it.
   *
   * <p>The concurrent combinators, like {@code parZip} or {@code race}, always join or cancel the
   * programs they fork, so this only matters for programs forked directly.
   *
   * @return a new program representing the forked computation
   */
  default Program<S, E, Fiber<E, T>> fork() {
    return fork(Concurrent.DEFAULT_EXECUTOR);
  }

  /**
   * Forks the program to be executed asynchronously using the provided executor.
   *
   * <p>The returned {@link Fiber} can be joined, cancelled or polled. Cancelling it cancels the
   * program: it stops at its next step and runs its finalizers.
   *
   * <p>If the executor refuses to run the program, like a {@code RejectedExecutionException} of a
   * full or shut down executor, the fork doesn't fail: the returned fiber fails with that error.
   *
   * <p>If the program that forks it runs in a fiber, like a forked program, a branch of a
   * concurrent combinator such as {@code parZip}, or a supervised program, the forked program is
   * its child, and it doesn't outlive it: when that program ends, however it ends, the forked
   * program is cancelled if it's still running, and that program only completes once the forked
   * program has stopped and run its finalizers. To keep its result, join it before.
   *
   * <p>Otherwise, the forked program has no parent: it isn't cancelled with the program that forks
   * it, nobody waits for it, and it keeps running until it finishes or its fiber is cancelled. That
   * is the case of a program forked:
   * <ul>
   *   <li>by a program evaluated directly, not in a fiber, like with {@code eval} called from the
   *   main method;</li>
   *   <li>in an uncancelable region, like a finalizer.</li>
   * </ul>
   *
   * <p>A child that doesn't stop right away when it's cancelled delays the program that forked it:
   * with one running a blocking task, it waits until the task returns (use
   * {@link #interruptibleTask} to stop it), and one that runs forever inside {@code uncancelable}
   * keeps it from completing.
   *
   * <p>A fiber that escapes the program that forked it, like one returned as its result, is
   * cancelled when that program ends, unless it has no parent. Even if it has already finished,
   * it ends as cancelled if it's still running its finalizers then, and its result is lost. Use
   * {@link #forkDaemon()} or a {@link Supervisor} for a program that must outlive the one that
   * forks it.
   *
   * <p>The concurrent combinators, like {@code parZip} or {@code race}, always join or cancel the
   * programs they fork, so this only matters for programs forked directly.
   *
   * @param executor the executor used to execute the program asynchronously
   * @return a new program representing the forked computation
   */
  default Program<S, E, Fiber<E, T>> fork(Executor executor) {
    return new Forked<>(this, executor, false);
  }

  /**
   * Forks the program like {@link #fork()}, but not as a child of the program that forks it: it
   * isn't cancelled when that program ends or is cancelled, and nobody waits for it. It runs until
   * it finishes or the returned fiber is cancelled.
   *
   * <p>Nothing else stops it, so prefer a {@link Supervisor} when its lifetime must be bounded by a
   * scope.
   *
   * @return a new program representing the forked computation
   */
  default Program<S, E, Fiber<E, T>> forkDaemon() {
    return forkDaemon(Concurrent.DEFAULT_EXECUTOR);
  }

  /**
   * Like {@link #forkDaemon()}, but the program runs in the given executor.
   *
   * @param executor the executor used to execute the program asynchronously
   * @return a new program representing the forked computation
   */
  default Program<S, E, Fiber<E, T>> forkDaemon(Executor executor) {
    return new Forked<>(this, executor, true);
  }

  /**
   * Adds a timeout to the program using the provided delay and virtual threads.
   *
   * <p>If the timeout expires first, the program is cancelled, it stops at its next step and runs
   * its finalizers, and then the resulting program fails with a {@link TimeoutException}.
   *
   * <p>The cancellation is a request: if the program finishes successfully before it observes it,
   * its result is returned instead of the timeout, so a value that the program has already
   * consumed, like an element taken from a {@link Queue}, is not lost.
   *
   * @param delay the delay of the timeout
   * @return a new program representing the computation with timeout
   */
  default Program<S, E, T> timeout(Delay delay) {
    return timeout(delay, Concurrent.DEFAULT_EXECUTOR);
  }

  /**
   * Adds a timeout to the program using the provided delay and executor.
   *
   * <p>If the timeout expires first, the program is cancelled, it stops at its next step and runs
   * its finalizers, and then the resulting program fails with a {@link TimeoutException}.
   *
   * <p>The cancellation is a request: if the program finishes successfully before it observes it,
   * its result is returned instead of the timeout, so a value that the program has already
   * consumed, like an element taken from a {@link Queue}, is not lost.
   *
   * <p>If the delay is {@link Delay#ZERO}, this method returns a program that raises {@link TimeoutException}
   * without running the program at all, not even an uncancelable one. If the delay is
   * {@link Delay#MAX}, there is no timeout: it returns the original program untouched.
   *
   * @param delay the delay of the timeout
   * @param executor the executor used to run the program and its timeout in parallel
   * @return a new program representing the computation with timeout
   */
  default Program<S, E, T> timeout(Delay delay, Executor executor) {
    return Concurrent.timeout(this, delay, executor);
  }

  /**
   * Makes the program uncancelable: it always runs to completion.
   *
   * <p>A cancellation requested while the program runs is not ignored, it is deferred: it takes
   * effect at the first step after the program finishes. If there is no step left, because the
   * program is the whole forked computation, it completes normally with its own result. Use it for
   * steps that must not be interrupted half-way, like committing a transaction.
   *
   * <p>Keep in mind that:
   * <ul>
   *   <li>The concurrent combinators, like {@code parZip}, {@code either}, {@code race} or
   *   {@link #timeout(Delay)}, complete only once their cancelled programs have stopped, so they
   *   wait for an uncancelable program to finish.</li>
   *   <li>{@link #timeout(Delay)} returns the result of an uncancelable program that finishes
   *   successfully, even if the timeout expired meanwhile: the work was done, so it is not reported
   *   as a failure. For example, {@code commit.uncancelable().timeout(d)} returns the result of the
   *   commit, only once it is done, however long it takes. It fails with a {@link TimeoutException}
   *   only if the program ends cancelled.</li>
   *   <li>{@code race}, {@code either} and {@code parAny} discard the result of the program that
   *   loses, even if it was uncancelable and completed successfully: its effects happened, but
   *   its value is lost.</li>
   *   <li>The programs forked while it runs can't be cancelled either, and a cancelled program doesn't
   *   wait for them.</li>
   * </ul>
   *
   * @return a new program representing the uncancelable computation
   */
  default Program<S, E, T> uncancelable() {
    if (this instanceof Uncancelable) {
      return this;
    }
    return new Uncancelable<>(this);
  }

  /**
   * Ensures that the finalizer program is executed after the current program, regardless of success or failure.
   *
   * <p>The finalizer also runs when the program throws an exception or is cancelled, and it can't be
   * cancelled itself. The finalizer can't fail with an error, only throw an exception, which
   * replaces the result of the program. If the program threw an exception or was cancelled, that
   * exception goes on and the one of the finalizer is added to it as suppressed, like
   * try-with-resources does.
   *
   * @param finalizer the program to be executed as a finalizer
   * @return a new program representing the computation with the finalizer
   */
  default Program<S, E, T> ensuring(Program<S, Void, ?> finalizer) {
    requireNonNull(finalizer);
    return onExit(_ -> finalizer);
  }

  /**
   * Runs the finalizer only when the program is cancelled, before the cancellation goes on.
   *
   * <p>The finalizer doesn't run when the program completes, fails or throws an exception, and it
   * can't be cancelled itself, nor fail with an error. Use it to undo the work of a program that
   * was interrupted, like rolling back a transaction. To run it in every case, use
   * {@link #ensuring(Program)}.
   *
   * <p>A program is cancelled when its own cancellation is requested: joining a forked program that
   * was cancelled is an ordinary exception for the program that joins it, and doesn't run the
   * finalizer.
   *
   * <p>It also runs when the program is inside an uncancelable region and the cancellation reaches
   * it from a polled part, like the release of a bracket.
   *
   * @param finalizer the program to be executed if the program is cancelled
   * @return a new program representing the computation with the finalizer
   */
  default Program<S, E, T> onCancel(Program<S, Void, ?> finalizer) {
    requireNonNull(finalizer);
    return onExit(outcome -> outcome instanceof Outcome.Canceled ? finalizer : unit());
  }

  /**
   * Runs the specified finalizer when this program terminates, regardless of its outcome.
   *
   * <p>The finalizer receives an {@link Outcome} describing how this program terminated:
   * <ul>
   *   <li>{@link Outcome.Succeeded} if the program completed successfully.</li>
   *   <li>{@link Outcome.Failed} if the program failed with a typed error.</li>
   *   <li>{@link Outcome.Errored} if the program terminated with an exception.</li>
   *   <li>{@link Outcome.Canceled} if the program was canceled.</li>
   * </ul>
   *
   * <p>The outcome is {@link Outcome.Canceled} when this program's cancellation unwinds through it,
   * also from a polled program inside an uncancelable region, and {@link Outcome.Errored} for any
   * other exception, including the cancellation of a joined fiber.
   *
   * <p>The finalizer is executed uncancelably, so it is allowed to complete even if
   * cancellation has been requested. Its own typed error channel is {@code Void}.
   *
   * <p>If the finalizer terminates successfully, the original outcome is preserved.
   * If it throws an exception, that exception becomes the result of the
   * combined program. When the original program already terminated with an exception
   * or was canceled, an exception thrown by the finalizer is added as a suppressed
   * exception to the original cause.
   *
   * @param finalizer the function that produces the finalizer program for the outcome
   * @return a program that runs the finalizer when this program terminates
   */
  default Program<S, E, T> onExit(
      Function<? super Outcome<E, T>, ? extends Program<S, Void, ?>> finalizer) {
    return new Finalize<>(this, finalizer);
  }

  /**
   * Creates a new program that memoizes the result of the current program, caching it for future evaluations.
   *
   * @return a new program representing the memoized computation
   */
  default Program<S, E, T> memoized() {
    if (this instanceof Memoized) {
      return this;
    }
    return new Memoized<>(this);
  }

  /**
   * Creates a function that maps a value to a memoized program using the provided function.
   *
   * <p>Recursive calls must be wrapped in {@link #suspend(Supplier)}, so they happen during evaluation
   * instead of while the program is being built. Calling the memoized function directly from inside
   * {@code function} updates the cache while it is already being updated, which can fail with
   * {@code IllegalStateException: Recursive update}. For recursive functions, prefer
   * {@link #memoizeRecursive(BiFunction)}, which does this for you.
   *
   * @param function the function used to map the value to a program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the input value
   * @param <R> the type of the result
   * @return a function that maps a value to a memoized program
   */
  static <S, E, T, R> Function<T, Program<S, E, R>> memoize(
      Function<? super T, ? extends Program<S, E, R>> function) {
    final Map<T, Program<S, E, R>> cache = new ConcurrentHashMap<>();
    final var memoized = function.andThen(Program::memoized);
    return input -> cache.computeIfAbsent(input, memoized);
  }

  /**
   * Creates a function for recursive programs. The provided function receives the function itself
   * as its first argument, to be used for the recursive calls.
   *
   * <p>Recursive calls made through that argument are suspended, so they happen during evaluation
   * and use the interpreter's stack instead of the Java call stack.
   *
   * <pre>{@code
   * Function<Integer, Program<Void, Void, Integer>> fib = Program.recursive((self, n) -> n < 2
   *     ? Program.success(1)
   *     : Combine.zip(self.apply(n - 2), self.apply(n - 1), Integer::sum));
   * }</pre>
   *
   * @param function the function used to map the value to a program, receiving function itself
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the input value
   * @param <R> the type of the result
   * @return a function that maps a value to a program
   */
  static <S, E, T, R> Function<T, Program<S, E, R>> recursive(
      BiFunction<Function<T, Program<S, E, R>>, ? super T, ? extends Program<S, E, R>> function) {
    return new Function<>() {
      // recursive calls are suspended so they don't update the cache while it's being updated
      final Function<T, Program<S, E, R>> self = input -> suspend(() -> apply(input));

      @Override
      public Program<S, E, R> apply(T input) {
        return function.apply(self, input);
      }
    };
  }

  /**
   * Creates a memoized function for recursive programs. The provided function receives the memoized
   * function itself as its first argument, to be used for the recursive calls.
   *
   * <p>Recursive calls made through that argument are suspended, so they happen during evaluation
   * and use the interpreter's stack instead of the Java call stack.
   *
   * <pre>{@code
   * Function<Integer, Program<Void, Void, Integer>> fib = Program.memoizeRecursive((self, n) -> n < 2
   *     ? Program.success(1)
   *     : Combine.zip(self.apply(n - 2), self.apply(n - 1), Integer::sum));
   * }</pre>
   *
   * @param function the function used to map the value to a program, receiving the memoized function itself
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the input value
   * @param <R> the type of the result
   * @return a function that maps a value to a memoized program
   */
  static <S, E, T, R> Function<T, Program<S, E, R>> memoizeRecursive(
      BiFunction<Function<T, Program<S, E, R>>, ? super T, ? extends Program<S, E, R>> function) {
    final Map<T, Program<S, E, R>> cache = new ConcurrentHashMap<>();
    return new Function<>() {
      // recursive calls are suspended so they don't update the cache while it's being updated
      final Function<T, Program<S, E, R>> self = input -> suspend(() -> apply(input));

      @Override
      public Program<S, E, R> apply(T input) {
        return cache.computeIfAbsent(input, key -> function.apply(self, key).memoized());
      }
    };
  }

  /**
   * Creates a new program that represents a sleep for the given delay.
   *
   * <p>Cancelling the sleep cancels its delay too, so a cancelled sleep, like the one of a
   * {@link #timeout(Delay)} that didn't expire, doesn't stay scheduled until the delay expires.
   *
   * <p>If the delay is {@link Delay#ZERO}, this method returns {@link #unit()}.
   * If the delay is {@link Delay#MAX}, it sleeps forever: it returns {@link #never()}.
   *
   * @param delay the time to sleep
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a new program representing a sleep
   */
  static <S, E> Program<S, E, Unit> sleep(Delay delay) {
    if (delay.isZero()) {
      return unit();
    }
    if (delay.isMax()) {
      return never();
    }
    return asyncCancelable((_, callback) -> {
      // completed directly on the scheduler thread: the program continues on the thread that waits
      // for it, not on an executor, and handing the completion to the executor of a fork could
      // queue it behind that waiting thread forever
      var scheduled = DelayScheduler.schedule(delay, () -> callback.complete(Result.unit()));
      return task(() -> scheduled.cancel(false));
    });
  }

  /**
   * Creates a function that validates a value using the provided validators.
   *
   * @param validators the validators used to validate the value
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the value to be validated
   * @return a function that validates a value
   */
  @SafeVarargs
  static <S, E, T> Function<T, Program<S, Collection<E>, T>> validator(Validator<S, E, T>... validators) {
    return value -> validate(value, validators);
  }

  /**
   * Validates a value using the provided validators.
   *
   * @param value the value to be validated
   * @param validators the validators used to validate the value
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the value to be validated
   * @return a new program representing the validation computation
   */
  @SafeVarargs
  static <S, E, T> Program<S, Collection<E>, T> validate(T value, Validator<S, E, T>... validators) {
    return traverse(v -> v.apply(value), validators)
        .transform(validations -> validations.fold(
            _ -> Result.success(value),
            result -> Validation.combine(result).fold(() -> Result.success(value), Result::failure)));
  }

  /**
   * The result of a timed program, with the time it took to execute and its result.
   *
   * @param duration the time it took to execute the program
   * @param value the result of the program
   * @param <T> the type of the result
   */
  record ElapsedTime<T>(Duration duration, T value) {}

  private <F, R> Program<S, F, R> transform(
      Function<? super Result<E, T>, ? extends Result<F, R>> transform) {
    return new Transformed<>(this, transform);
  }

  // the result of the program as its value, a typed error included: it can't fail with an error,
  // but an exception still goes on as it is
  private Program<S, Void, Result<E, T>> materialize() {
    return transform(Result::success);
  }

  private static <E, T, A> void completeWith(CompletableFuture<Result<E, T>> callback,
      CompletableFuture<? extends A> future, Function<? super A, ? extends Result<E, T>> adapter) {
    // not async: completing the callback is cheap, and it avoids depending on the common pool.
    // The returned future can be ignored because the action cannot throw
    var _ = future.whenComplete((result, error) -> {
      if (error != null) {
        callback.completeExceptionally(error);
      } else if (result != null) {
        callback.complete(adapter.apply(result));
      } else {
        // a program can't produce null, so a future completed with null fails instead
        callback.completeExceptionally(new NullPointerException());
      }
    });
  }

  private static <T> ElapsedTime<T> elapsedTime(Long start, Long end, T value) {
    return new ElapsedTime<>(Duration.ofNanos(end - start), value);
  }
}
