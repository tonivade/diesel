/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.bracketCaseFull;
import static com.github.tonivade.diesel.Combine.chain;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Program.access;
import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.never;
import static com.github.tonivade.diesel.Program.raise;
import static com.github.tonivade.diesel.Program.sleep;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.supply;
import static com.github.tonivade.diesel.Program.suspend;
import static com.github.tonivade.diesel.Program.task;
import static com.github.tonivade.diesel.Program.unit;
import static com.github.tonivade.diesel.Program.widen;
import static com.github.tonivade.diesel.Tuple2.tuple;
import static java.util.Objects.requireNonNull;
import com.github.tonivade.diesel.Program.Poll;
import com.github.tonivade.purefun.Kind;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * A resource whose acquisition and release are managed together.
 *
 * <p>A resource describes how to acquire a value and how to release it when it is no longer
 * needed. Acquisition is deferred until {@link #use(Function)} is executed. Each execution
 * evaluates the acquisition program again.
 *
 * <p>Resources can be composed using {@link #map(Function)} and {@link #flatMap(Function)}.
 * When resources are composed, they are released in reverse order of acquisition, ensuring that
 * dependent resources are released before the resources they depend on.
 *
 * <p>Resources are always released after use, including when the computation fails, throws an
 * exception, or is cancelled.
 *
 * <p>The release of a resource made with {@link #makeCase(Program, BiFunction)} also receives how
 * the resource was used, as an {@link Outcome}, like a transaction that commits or rolls back.
 *
 * <p>Acquisition can't be cancelled: once {@link #use(Function)} starts acquiring, the
 * acquisition runs to the end, so that whatever is acquired is also released. The only exceptions
 * are the waits that a resource made with {@link #makeFull(Function, Function)} wraps with its
 * {@link Poll}, and the delays of {@link #retry(int, Delay)}: a cancellation during them stops
 * the acquisition, and the resources already acquired are released.
 *
 * <p>A release action cannot fail through the program's error channel, but it may throw an
 * exception. If a release action throws, that exception replaces the result of the computation
 * being finalized. Like in try-with-resources, if the computation already threw an exception, or
 * an inner release threw one, that one goes on and the next ones are added to it as suppressed.
 * If the computation failed with an error instead, the exception of the release replaces that
 * error, which is lost, because an error can't be added as suppressed.
 *
 * <p>A program forked during the acquisition isn't cancelled with the program that uses the
 * resource, because it's forked in an uncancelable region. If the resource starts a background
 * program, its release must cancel it.
 *
 * @param <S> the type of the state
 * @param <E> the type of the error
 * @param <A> the type of the acquired resource
 */
public final class Resource<S, E, A> implements Kind<Resource<S, E, ?>, A> {

  // builds the acquisition with the Poll of the uncancelable region that use opens: it returns the
  // acquired value and its release, which receives how the use ended. The release can't fail with
  // an error, like the programs returned by fold, so changing the error type of the resource
  // doesn't affect it
  private final Function<Poll, Program<S, E, Tuple2<A, Release<S>>>> acquire;

  // the acquisition is built lazily, when it runs: combinators like flatMap call the acquisition of
  // the previous resource, so building it eagerly would nest a Java call for each step of a long
  // chain, like a map in a loop, and overflow the stack
  private Resource(Function<Poll, Program<S, E, Tuple2<A, Release<S>>>> acquire) {
    requireNonNull(acquire);
    this.acquire = poll -> suspend(() -> acquire.apply(poll));
  }

  /**
   * Converts a higher-kinded value to a {@code Resource}.
   *
   * @param value the value to convert
   * @param <S> the state type
   * @param <E> the error type
   * @param <A> the element type
   * @return the value as a {@code Resource}
   */
  @SuppressWarnings("unchecked")
  public static <S, E, A> Resource<S, E, A> toResource(Kind<Resource<S, E, ?>, ? extends A> value) {
    return (Resource<S, E, A>) value;
  }

  /**
   * Maps the acquired value while preserving its release action.
   *
   * <p>The mapper is applied after acquisition. The original resource is still released when
   * the resulting resource is used.
   *
   * @param mapper the function used to transform the acquired value
   * @param <B> the type of the mapped value
   * @return a resource containing the mapped value
   */
  public <B> Resource<S, E, B> map(Function<? super A, ? extends B> mapper) {
    return evalMap(a -> supply(() -> mapper.apply(a)));
  }

  /**
   * Runs a program with the acquired value, as part of the acquisition, while preserving its
   * release action.
   *
   * <p>Like the rest of the acquisition, the program can't be cancelled. If it fails, or throws
   * an exception, the original resource is released before the failure is propagated.
   *
   * @param mapper the function used to create a program from the acquired value
   * @param <B> the type of the result of the program
   * @return a resource containing the result of the program
   */
  public <B> Resource<S, E, B> evalMap(Function<? super A, ? extends Program<S, E, B>> mapper) {
    // keeps the same release instead of adding a new resource with an empty one, but the release
    // isn't installed until the whole acquisition returns, so it must run here if the program fails
    return new Resource<>(poll -> pipe(
        acquire.apply(poll),
        ta -> releaseOnFailure(
            suspend(() -> mapper.apply(ta.first()).map(b -> tuple(b, ta.second()))),
            ta.second())));
  }

  /**
   * Runs a program with the acquired value, as part of the acquisition, and keeps the acquired
   * value, like {@link #evalMap(Function)} but discarding the result of the program.
   *
   * @param mapper the function used to create a program from the acquired value
   * @return a resource containing the same value
   */
  public Resource<S, E, A> evalTap(Function<? super A, ? extends Program<S, E, ?>> mapper) {
    return evalMap(a -> mapper.apply(a).map(_ -> a));
  }

  /**
   * Maps the error produced during resource acquisition.
   *
   * <p>The release action is preserved unchanged.
   *
   * @param mapper the function used to transform the error
   * @param <F> the type of the mapped error
   * @return a resource with the mapped error type
   */
  public <F> Resource<S, F, A> mapError(Function<? super E, ? extends F> mapper) {
    return new Resource<>(poll -> acquire.apply(poll).mapError(mapper));
  }

  /**
   * Composes this resource with another resource that depends on its acquired value.
   *
   * <p>The mapper is applied after the first resource has been acquired. If acquiring the next
   * resource fails, throws an exception, or the mapper itself throws, the first resource is
   * released before the failure is propagated.
   *
   * <p>When both resources are acquired successfully, the second resource is released before
   * the first one.
   *
   * @param mapper the function used to create the next resource
   * @param <B> the type of the resulting resource
   * @return a resource representing the composition of both resources
   */
  public <B> Resource<S, E, B> flatMap(Function<? super A, ? extends Resource<S, E, B>> mapper) {
    return new Resource<>(poll -> acquire.apply(poll).flatMap(ta -> acquireNext(poll, ta, mapper)));
  }

  /**
   * Composes this resource with another one that needs the value of this one as its environment,
   * like a repository that needs a database.
   *
   * <p>It's the same as {@code flatMap(a -> next.provide(a))}: the next resource is acquired after
   * this one, with the acquired value as its environment, and it's released before this one. If
   * acquiring the next resource fails, or throws an exception, this one is released before the
   * failure is propagated.
   *
   * <p>Unlike {@link Program#andThen(Program)}, which ignores the value of the first program, the
   * value of this resource is the environment of the next one: to acquire independent resources,
   * use {@link Combine#zip(Resource, Resource, com.github.tonivade.diesel.function.Finisher2)}.
   *
   * <p>To use the same value in more than one resource, use {@link #flatMap(Function)} instead, so
   * it's acquired only once:
   * {@code database.flatMap(db -> zip(repository.provide(db), audit.provide(db), Services::new))}.
   *
   * @param next the resource that needs the value of this one as its environment
   * @param <B> the type of the value of the next resource
   * @return a resource with the value of the next resource and the environment of this one
   */
  public <B> Resource<S, E, B> andThen(Resource<? super A, E, B> next) {
    requireNonNull(next);
    return flatMap(next::provide);
  }

  /**
   * Recovers from an acquisition error by creating another resource.
   *
   * <p>If this resource is acquired successfully, the mapper is not evaluated. If acquisition
   * fails, the mapper is applied to the error and the resulting resource is acquired instead.
   *
   * <p>Only an error of the acquisition is handled: an exception thrown during the acquisition is
   * propagated as it is.
   *
   * @param mapper the function used to create a resource from the acquisition error
   * @param <F> the error type of the resulting resource
   * @return a resource that falls back to another resource when acquisition fails
   */
  public <F> Resource<S, F, A> flatMapError(Function<? super E, ? extends Resource<S, F, A>> mapper) {
    return new Resource<>(poll -> acquire.apply(poll).flatMapError(e -> {
      var next = mapper.apply(e);
      return next.acquire.apply(poll);
    }));
  }

  /**
   * Acquires this resource with an environment derived from the environment of the program that
   * uses it, like {@link Program#local(Function)}.
   *
   * <p>The mapper is called once each time the resource is acquired, and the release runs with
   * the same environment as the acquisition, even if the mapper would return another one by then.
   * The program that uses the value runs with its own environment, not with the derived one.
   *
   * <p>If the mapper throws an exception, nothing is acquired and the exception is propagated.
   *
   * @param mapper the function that creates the environment of this resource from the current one
   * @param <R> the type of the environment of the program that uses the resource
   * @return a resource that acquires and releases this one with the environment created by the mapper
   * @see #provide(Object)
   */
  public <R> Resource<R, E, A> local(Function<? super R, ? extends S> mapper) {
    requireNonNull(mapper);
    return new Resource<>(poll -> Program.<R, E, S>access(mapper).flatMap(
        environment -> acquireWith(poll, environment)));
  }

  /**
   * Acquires and releases this resource with the given environment, ignoring the environment of the
   * program that uses it. Like {@link #local(Function)} with a mapper that always returns the given
   * environment.
   *
   * @param environment the environment of this resource
   * @param <R> the type of the environment of the program that uses the resource
   * @return a resource that acquires and releases this one with the given environment
   * @see #local(Function)
   */
  public <R> Resource<R, E, A> provide(S environment) {
    return local(_ -> environment);
  }

  /**
   * Shares this resource: returns a resource whose value is another resource, which acquires this
   * one at most once, the first time it's used, and gives the same value to every use.
   *
   * <p>The inner resource can be used any number of times while the outer one is in use, even
   * concurrently: the first use acquires this resource, with its own environment, and the others
   * wait for it and get the same value, acquired with that environment: for instance, the mapper of
   * {@link #local(Function)} runs only once. Releasing the inner resource does nothing: this
   * resource is released when the outer use ends, with its outcome. If the inner resource is never
   * used, nothing is acquired or released.
   *
   * <p>The inner resource can only be used while the outer one is in use: once the outer one is
   * released, using it fails with an {@link IllegalStateException}, instead of acquiring something
   * that nobody would release. Like the value of any resource, it must not be used by a program
   * that outlives the outer use, like a fork with no parent: a use still running when the outer use
   * ends isn't waited for. A fork inside a fiber is a child of the outer use, so it's cancelled and
   * waited for before the release.
   *
   * <p>If the acquisition fails or throws an exception, every use fails the same way, with the same
   * exception, and it isn't tried again. If it's cancelled, the next use tries again.
   *
   * <p>Each use of the outer resource shares its own value: using the outer resource again acquires
   * this one again. Unlike {@link #flatMap(Function)}, which acquires this resource before anything
   * else, the acquisition is lazy: if no use needs it, it's never acquired. For instance, a database
   * that only some requests need is opened at most once, by the first request that needs it, and
   * not at all if none does:
   * <pre>{@code
   * database.memoize().use(db -> traverse(request -> request.needsDatabase()
   *     ? db.use(request::query)
   *     : request.answer(), requests))
   * }</pre>
   *
   * @return a resource whose value acquires this resource at most once
   */
  public Resource<S, E, Resource<S, E, A>> memoize() {
    return new Resource<>(_ -> supply(() -> {
      var memo = new Memo<>(this);
      return tuple(memo.resource(), memo::release);
    }));
  }

  /**
   * Acquires the resource, uses it, and releases it when the computation finishes.
   *
   * <p>The release action is executed regardless of whether the use computation succeeds,
   * fails, throws an exception, or is cancelled.
   *
   * <p>The resource is acquired each time the returned program is evaluated.
   *
   * @param use the function used to create a program from the acquired value
   * @param <B> the type of the result
   * @return a program that manages the complete resource lifecycle
   */
  public <B> Program<S, E, B> use(Function<? super A, ? extends Program<S, E, B>> use) {
    return bracketCaseFull(
        acquire,
        ta -> use.apply(ta.first()),
        (ta, outcome) -> ta.second().apply(outcome));
  }

  /**
   * Acquires the resource and keeps it until the program is cancelled, then releases it.
   *
   * <p>It's useful for resources that do their work by themselves, like a server or a
   * {@link #background(Program) background} program, that must run until the application stops.
   *
   * @param <B> the type of the result, which is never produced
   * @return a program that never completes successfully
   */
  public <B> Program<S, E, B> useForever() {
    return use(_ -> never());
  }

  /**
   * Uses this resource if its acquisition succeeds, or falls back to another resource otherwise.
   *
   * <p>The alternative resource is acquired only when this resource fails during acquisition.
   * Errors from the alternative resource are propagated normally.
   *
   * <p>The alternative resource has the same error type as this resource. To fall back to a
   * resource with another error type, use {@link #flatMapError(Function)}, like
   * {@code resource.flatMapError(_ -> other)}.
   *
   * <p>Only an error of the acquisition is handled: an exception thrown during the acquisition is
   * propagated as it is.
   *
   * @param other the alternative resource to acquire when this resource fails
   * @return a resource that falls back to the given alternative
   */
  public Resource<S, E, A> orElse(Resource<S, E, A> other) {
    return flatMapError(_ -> other);
  }

  /**
   * Folds both the acquisition error and the acquired value into a new resource.
   *
   * <p>If acquisition fails, {@code mapError} is applied to the error and the resource it returns
   * is acquired instead. If acquisition succeeds, {@code mapper} is applied to the acquired value,
   * like {@link #flatMap(Function)}: both resources are released, the new one first.
   *
   * <p>Only an error of the acquisition is handled: an exception thrown during the acquisition is
   * propagated as it is.
   *
   * @param mapError the function used to handle an acquisition error
   * @param mapper the function used to transform an acquired value into another resource
   * @param <F> the error type of the resulting resource
   * @param <B> the value type of the resulting resource
   * @return a resource representing the folded computation
   */
  public <F, B> Resource<S, F, B> foldMap(
      Function<? super E, ? extends Resource<S, F, B>> mapError,
      Function<? super A, ? extends Resource<S, F, B>> mapper) {
    return new Resource<>(poll -> acquire.apply(poll).foldMap(
        error -> {
          var next = mapError.apply(error);
          return next.acquire.apply(poll);
        },
        ta -> acquireNext(poll, ta, mapper)));
  }

  // waits for the acquisitions forked by Concurrent.parZip, which documents how it behaves, and
  // builds the value from them once all are acquired. Like Fiber.joinAll for programs
  static <S, E, R> Resource<S, E, R> joinAll(List<Acquisition<S, E, ?>> acquisitions, Supplier<R> value) {
    var copy = List.copyOf(acquisitions);
    requireNonNull(value);
    return new Resource<>(poll -> awaitAll(poll, copy, value));
  }

  /**
   * Tries this resource first and falls back to another resource if acquisition fails.
   *
   * <p>The resulting resource contains an {@link Either#left(Object)} when this resource
   * succeeds, or an {@link Either#right(Object)} when the alternative resource succeeds.
   *
   * <p>Only the successfully acquired resource is released.
   *
   * <p>If both acquisitions fail, the resulting resource fails with the error of the alternative
   * one, and the error of this resource is discarded.
   *
   * <p>Only an error of the acquisition is handled: an exception thrown during the acquisition is
   * propagated as it is.
   *
   * @param other the alternative resource to acquire when this resource fails
   * @param <B> the type of the alternative resource
   * @return a resource containing the value of the successful acquisition
   */
  public <B> Resource<S, E, Either<A, B>> either(Resource<S, E, B> other) {
    return new Resource<>(poll -> {
      return chain(acquire.apply(poll).<E, Either<Tuple2<A, Release<S>>, Tuple2<B, Release<S>>>>foldMap(
          _ -> other.acquire.apply(poll).map(Either::right),
          acquired -> success(Either.left(acquired))),
          e -> e.fold(
              a -> tuple(Either.left(a.first()), a.second()),
              b -> tuple(Either.right(b.first()), b.second())));
    });
  }

  /**
   * Retries resource acquisition once when it fails with an error.
   *
   * <p>Each retry performs a new acquisition attempt. Any resources acquired during a failed
   * attempt are released before the next attempt begins. Exceptions thrown during acquisition
   * are not retried.
   *
   * @return a resource that retries acquisition once
   */
  public Resource<S, E, A> retry() {
    return retry(1);
  }

  /**
   * Retries resource acquisition when it fails with an error, up to {@code maxRetries} times.
   *
   * <p>The initial acquisition is followed by at most {@code maxRetries} additional attempts.
   * Any resources acquired during a failed attempt are released before the next attempt begins.
   * Exceptions thrown during acquisition are not retried.
   *
   * @param maxRetries the maximum number of additional acquisition attempts
   * @return a resource that retries acquisition up to the specified number of times
   */
  public Resource<S, E, A> retry(int maxRetries) {
    return retry(Schedule.recurs(maxRetries));
  }

  /**
   * Retries resource acquisition once when it fails with an error, waiting for the specified
   * duration between attempts.
   *
   * <p>Any resources acquired during the failed attempt are released before the next attempt
   * begins. Exceptions thrown during acquisition are not retried.
   *
   * @param delay the duration to wait before retrying
   * @return a resource that retries acquisition once after the specified delay
   */
  public Resource<S, E, A> retry(Delay delay) {
    return retry(1, delay);
  }

  /**
   * Retries resource acquisition when it fails with an error, up to {@code maxRetries} times,
   * waiting for the specified duration between attempts.
   *
   * <p>The initial acquisition is followed by at most {@code maxRetries} additional attempts.
   * Any resources acquired during a failed attempt are released before the next attempt begins.
   * Exceptions thrown during acquisition are not retried.
   *
   * <p>Unlike the rest of the acquisition, the delays can be cancelled.
   *
   * @param maxRetries the maximum number of additional acquisition attempts
   * @param delay the duration to wait between attempts
   * @return a resource that retries acquisition up to the specified number of times
   */
  public Resource<S, E, A> retry(int maxRetries, Delay delay) {
    return retry(Schedule.<S, E>recurs(maxRetries).and(Schedule.spaced(delay)));
  }

  /**
   * Retries resource acquisition according to the specified schedule whenever
   * acquisition fails with a typed error.
   *
   * <p>After a failed acquisition, the schedule is evaluated with the error.
   * If the schedule is done, the acquisition fails with the original error.
   * If the schedule continues, its delay is applied before attempting to
   * acquire the resource again.
   *
   * <p>Any resources acquired during a failed attempt are released before
   * the next attempt begins. Exceptions thrown during acquisition are not
   * retried.
   *
   * <p>Unlike the rest of the acquisition, the delays between attempts can
   * be cancelled.
   *
   * @param schedule the policy that determines whether to retry and the delay
   *        before the next acquisition attempt
   * @return a resource that retries acquisition according to the specified schedule
   */
  public Resource<S, E, A> retry(Schedule<S, E> schedule) {
    return new Resource<>(poll -> retryLoop(poll, schedule));
  }

  /**
   * Creates a resource from an already available value.
   *
   * <p>The value is not acquired through a program and no release action is performed.
   *
   * @param resource the value to wrap
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <A> the type of the value
   * @return a resource containing the given value
   */
  public static <S, E, A> Resource<S, E, A> of(A resource) {
    return eval(success(resource));
  }

  /**
   * Creates a resource from a program that acquires its value.
   *
   * <p>No release action is performed when the resource is used.
   *
   * @param resource the program that acquires the value
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <A> the type of the acquired value
   * @return a resource wrapping the given acquisition program
   */
  public static <S, E, A> Resource<S, E, A> eval(Program<S, E, A> resource) {
    return make(resource, _ -> unit());
  }

  /**
   * Creates a resource from an acquisition program and a release function.
   *
   * <p>The release function is evaluated when the resource is released, not when this method
   * is called. The resulting release program cannot fail through its error channel, but it may
   * throw an exception.
   *
   * @param acquire the program that acquires the resource
   * @param release the function used to release the acquired value
   * @param <S> the type of the state
   * @param <E> the type of the acquisition error
   * @param <A> the type of the acquired value
   * @return a resource that manages the acquired value and its release
   */
  public static <S, E, A> Resource<S, E, A> make(
      Program<S, E, A> acquire, Function<? super A, ? extends Program<S, Void, ?>> release) {
    return makeFull(_ -> acquire, release);
  }

  /**
   * Creates a resource whose acquisition can make some of its steps cancelable, and a release
   * function.
   *
   * <p>The acquisition runs in an uncancelable region, so once the value is acquired there is no
   * window where it could be lost before its release is guaranteed. The acquire function receives
   * a {@link Poll}: only the programs wrapped with it can be cancelled, like waiting for a
   * connection from an exhausted pool.
   *
   * <p>Wrap only the steps that wait, never the one that actually obtains the value: if a
   * cancellation arrives inside a polled program, the value isn't acquired yet, so it isn't
   * released either. So don't write {@code poll.apply(pool.open())}: a connection opened just when
   * the cancellation arrives would be lost without being released. If the resource is composed with
   * others, the resources already acquired are released.
   *
   * <p>A program forked during the acquisition, even inside a polled program, isn't cancelled with
   * the program that uses the resource, so the release must cancel it.
   *
   * <pre>{@code
   * Resource<S, E, Connection> connection = Resource.makeFull(
   *     poll -> pipe(
   *         poll.apply(pool.awaitAvailable()),  // only the wait is cancelable
   *         _ -> pool.open()),
   *     conn -> task(conn::close));
   * }</pre>
   *
   * @param acquire the function that receives the {@link Poll} and returns the acquisition
   * @param release the function used to release the acquired value
   * @param <S> the type of the state
   * @param <E> the type of the acquisition error
   * @param <A> the type of the acquired value
   * @return a resource that manages the acquired value and its release
   */
  public static <S, E, A> Resource<S, E, A> makeFull(
      Function<? super Poll, ? extends Program<S, E, A>> acquire,
      Function<? super A, ? extends Program<S, Void, ?>> release) {
    requireNonNull(release);
    return makeCaseFull(acquire, (a, _) -> release.apply(a));
  }

  /**
   * Creates a resource from an acquisition program and a release function that receives how the
   * resource was used.
   *
   * <p>Like {@link #make(Program, Function)}, but the release also receives the {@link Outcome} of
   * the program that used the resource, so it can act differently depending on how it ended, like
   * committing a transaction when it succeeded and rolling it back otherwise:
   * <ul>
   *   <li>{@link Outcome.Succeeded} with the result of {@code use}, if it succeeded.</li>
   *   <li>{@link Outcome.Failed} with the error, if it failed with an error.</li>
   *   <li>{@link Outcome.Errored} with the exception, if it threw one.</li>
   *   <li>{@link Outcome.Canceled}, if it was cancelled.</li>
   * </ul>
   *
   * <p>The outcome isn't typed: the release is created before the program that uses the resource,
   * and the error type of the resource can change, like with {@link #mapError(Function)}.
   *
   * <p>If the resource is composed with others, all of them receive the same outcome. If the
   * acquisition of a resource composed after this one fails, this one is released with the outcome
   * of that acquisition: its error, its exception, or {@link Outcome.Canceled}.
   *
   * <pre>{@code
   * Resource<S, E, Transaction> transaction = Resource.makeCase(
   *     db.begin(),
   *     (tx, outcome) -> outcome instanceof Outcome.Succeeded ? tx.commit() : tx.rollback());
   * }</pre>
   *
   * @param acquire the program that acquires the resource
   * @param release the function used to release the acquired value, with the outcome
   * @param <S> the type of the state
   * @param <E> the type of the acquisition error
   * @param <A> the type of the acquired value
   * @return a resource that manages the acquired value and its release
   */
  public static <S, E, A> Resource<S, E, A> makeCase(
      Program<S, E, A> acquire,
      BiFunction<? super A, ? super Outcome<?, ?>, ? extends Program<S, Void, ?>> release) {
    requireNonNull(acquire);
    return makeCaseFull(_ -> acquire, release);
  }

  /**
   * Creates a resource whose acquisition can make some of its steps cancelable, and a release
   * function that receives how the resource was used.
   *
   * <p>It combines {@link #makeFull(Function, Function)}, for the {@link Poll} of the acquisition,
   * and {@link #makeCase(Program, BiFunction)}, for the {@link Outcome} that the release receives.
   *
   * <p>The acquisition follows the same rules as {@code makeFull}: it runs in an uncancelable
   * region, and only the programs wrapped with the {@link Poll} can be cancelled, like waiting for
   * a connection. If a cancellation arrives there, the value isn't acquired, so it isn't released,
   * and the resources acquired before it are released with {@link Outcome.Canceled}.
   *
   * @param acquire the function that receives the {@link Poll} and returns the acquisition
   * @param release the function used to release the acquired value, with the outcome
   * @param <S> the type of the state
   * @param <E> the type of the acquisition error
   * @param <A> the type of the acquired value
   * @return a resource that manages the acquired value and its release
   */
  public static <S, E, A> Resource<S, E, A> makeCaseFull(
      Function<? super Poll, ? extends Program<S, E, A>> acquire,
      BiFunction<? super A, ? super Outcome<?, ?>, ? extends Program<S, Void, ?>> release) {
    requireNonNull(acquire);
    requireNonNull(release);
    return new Resource<>(poll -> acquire(poll, acquire, release));
  }

  /**
   * Creates a resource using the current program state to acquire its value, and a release
   * function.
   *
   * <p>The acquire function is evaluated when the resource is used. The release function is
   * evaluated when the resource is released, and the program it returns can't fail with an error,
   * only throw an exception.
   *
   * @param acquire the function used to acquire the value from the current state
   * @param release the function used to release the acquired value
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <A> the type of the acquired value
   * @return a resource that manages the acquired value and its release
   */
  public static <S, E, A> Resource<S, E, A> make(
      Function<? super S, ? extends A> acquire, Function<? super A, ? extends Program<S, Void, ?>> release) {
    return make(access(acquire), release);
  }

  /**
   * Creates a resource from a program that acquires an {@link AutoCloseable} value.
   *
   * <p>The acquired value is automatically closed when the resource is released.
   *
   * @param resource the program that acquires the closeable value
   * @param <S> the type of the state
   * @param <E> the type of the acquisition error
   * @param <A> the type of the acquired value
   * @return a resource that closes the acquired value when released
   */
  public static <S, E, A extends AutoCloseable> Resource<S, E, A> from(Program<S, E, A> resource) {
    return make(resource, Combine::close);
  }

  /**
   * Creates a resource from an acquisition program and a release consumer.
   *
   * <p>The consumer is invoked with the acquired value when the resource is released.
   * Exceptions thrown by the consumer are propagated as exceptions from the finalizer.
   *
   * @param resource the program that acquires the value
   * @param release the consumer used to release the acquired value
   * @param <S> the type of the state
   * @param <E> the type of the acquisition error
   * @param <A> the type of the acquired value
   * @return a resource that manages the acquired value and its release
   */
  public static <S, E, A> Resource<S, E, A> from(Program<S, E, A> resource, Consumer<? super A> release) {
    return make(resource, a -> task(() -> release.accept(a)));
  }

  /**
   * Creates a resource using the current program state to acquire an {@link AutoCloseable} value.
   *
   * <p>The acquired value is automatically closed when the resource is released.
   *
   * @param mapper the function used to acquire the closeable value from the current state
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <A> the type of the acquired value
   * @return a resource that closes the acquired value when released
   */
  public static <S, E, A extends AutoCloseable> Resource<S, E, A> from(Function<? super S, ? extends A> mapper) {
    return make(mapper, Combine::close);
  }

  /**
   * Creates a resource using the current program state to acquire its value.
   *
   * <p>The mapper is evaluated when the resource is used, and the release consumer is invoked
   * with the acquired value when the resource is released.
   *
   * @param mapper the function used to acquire the value from the current state
   * @param release the consumer used to release the acquired value
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <A> the type of the acquired value
   * @return a resource that manages the acquired value and its release
   */
  public static <S, E, A> Resource<S, E, A> from(Function<? super S, ? extends A> mapper, Consumer<? super A> release) {
    return from(access(mapper), release);
  }

  /**
   * Creates a resource that runs a program in the background while the resource is used.
   *
   * <p>The program is forked when the resource is acquired, using virtual threads, and it's
   * cancelled when the resource is released, whether {@code use} succeeds, fails, throws an
   * exception or is cancelled. The release waits until the program has stopped and its finalizers
   * have run, so the resources released after it, like the ones it depends on when it's composed
   * with {@link #flatMap(Function)}, can't be used by it anymore. If the program has an uncancelable
   * part, the release waits for it to finish.
   *
   * <p>The acquired value is a program that waits for the background program and returns its
   * result. The release ignores how the background program ended, so a failure or an exception
   * of it is only seen by joining it.
   *
   * <pre>{@code
   * Resource<S, E, Connection> resource = connection.flatMap(
   *     conn -> Resource.background(heartbeat(conn)).map(_ -> conn));
   * // when it's released, the heartbeat is cancelled and stops before the connection is closed
   * }</pre>
   *
   * @param program the program to run in the background
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result of the program
   * @return a resource whose value is a program that joins the background program
   * @see Program#fork()
   */
  public static <S, E, T> Resource<S, E, Program<S, E, T>> background(Program<S, E, T> program) {
    return background(program, Concurrent.DEFAULT_EXECUTOR);
  }

  /**
   * Creates a resource that runs a program in the background, using the given executor, while the
   * resource is used.
   *
   * <p>Like {@link #background(Program)}, but the program is forked using the given executor.
   *
   * @param program the program to run in the background
   * @param executor the executor used to fork the program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result of the program
   * @return a resource whose value is a program that joins the background program
   * @see Program#fork(Executor)
   */
  public static <S, E, T> Resource<S, E, Program<S, E, T>> background(Program<S, E, T> program, Executor executor) {
    return new Resource<>(_ -> chain(
        program.fork(executor),
        fiber -> tuple(fiber.join(), _ -> fiber.cancel())));
  }

  private Program<S, E, Tuple2<A, Release<S>>> retryLoop(Poll poll, Schedule<S, E> schedule) {
    // only the wait between attempts is cancelable: a failed attempt has already released what
    // it acquired, so nothing is lost if it's cancelled
    return suspend(
      () -> acquire.apply(poll).flatMapError(error ->
        pipe(
          widen(schedule.next(error)),
          decision -> decision.fold(
            () -> failure(error),
            (delay, next) ->
              pipe(
                poll.apply(sleep(delay)),
                _ -> retryLoop(poll, next))
              )
        )
      )
    );
  }

  // acquires the next resource once the previous one is acquired: if it fails, throws or the
  // mapper throws, the previous resource is released before the error goes on, so nothing leaks.
  // Once both are acquired, the inner one is released first, and the outer one even if it fails
  // A cancellation from a poll inside the next acquisition is handled the same way, and the
  // previous resource is released with Canceled
  private static <S, F, T, R> Program<S, F, Tuple2<R, Release<S>>> acquireNext(
      Poll poll,
      Tuple2<T, Release<S>> ta,
      Function<? super T, ? extends Resource<S, F, R>> mapper) {
    return releaseOnFailure(suspend(() -> {
          var next = mapper.apply(ta.first());
          return next.acquire.apply(poll);
        }),
        ta.second())
        .map(tb -> tuple(tb.first(), tb.second().andThen(ta.second())));
  }

  // the acquisition of a memoized resource: empty until its first use, and then the outcome of
  // that acquisition, which all the uses share. Closed once the outer resource is released.
  // closed is a marker, compared by identity, hence the suppression
  @SuppressWarnings("ReferenceEquality")
  private static final class Memo<S, E, A> {

    private final Resource<S, E, A> resource;
    private final AtomicReference<@Nullable CompletableFuture<Outcome<E, Tuple2<A, Release<S>>>>> acquisition =
        new AtomicReference<>();
    private final CompletableFuture<Outcome<E, Tuple2<A, Release<S>>>> closed = new CompletableFuture<>();

    private Memo(Resource<S, E, A> resource) {
      this.resource = resource;
    }

    Resource<S, E, A> resource() {
      return new Resource<>(this::acquire);
    }

    // the first use acquires, and the others wait for it, while they can be cancelled. The uses
    // release nothing: the release is for the outer resource
    private Program<S, E, Tuple2<A, Release<S>>> acquire(Poll poll) {
      return suspend(() -> {
        var mine = new CompletableFuture<Outcome<E, Tuple2<A, Release<S>>>>();
        var current = acquisition.compareAndExchange(null, mine);
        if (current == closed) {
          return raise(() -> new IllegalStateException("memoized resource used after it was released"));
        }
        if (current == null) {
          return resource.acquire.apply(poll)
              .onExit(outcome -> task(() -> complete(mine, outcome)))
              .map(ta -> tuple(ta.first(), noRelease()));
        }
        return pipe(
            poll.apply(Memo.<S, E, Outcome<E, Tuple2<A, Release<S>>>>await(current)),
            outcome -> shared(poll, outcome));
      });
    }

    // a cancelled acquisition is forgotten before the others see it, so the next use tries again
    private void complete(
        CompletableFuture<Outcome<E, Tuple2<A, Release<S>>>> mine, Outcome<E, Tuple2<A, Release<S>>> outcome) {
      if (outcome instanceof Outcome.Canceled) {
        acquisition.compareAndSet(mine, null);
      }
      mine.complete(outcome);
    }

    private Program<S, E, Tuple2<A, Release<S>>> shared(Poll poll, Outcome<E, Tuple2<A, Release<S>>> outcome) {
      return switch (outcome) {
        case Outcome.Succeeded<E, Tuple2<A, Release<S>>>(var acquired) -> success(tuple(acquired.first(), noRelease()));
        case Outcome.Canceled<E, Tuple2<A, Release<S>>> _ -> acquire(poll);
        default -> failWith(outcome);
      };
    }

    // releases what the first use acquired, if any, once its acquisition ends. Closed from now
    // on, so a later use can't acquire something that nobody would release
    Program<S, Void, Unit> release(Outcome<?, ?> how) {
      return suspend(() -> {
        var current = acquisition.getAndSet(closed);
        // nothing was acquired, or it was already released: the closed future never completes
        if (current == null || current == closed) {
          return unit();
        }
        return pipe(
            Memo.<S, Void, Outcome<E, Tuple2<A, Release<S>>>>await(current),
            outcome -> releaseIfAcquired(outcome, how));
      });
    }

    private static <S, F, T> Program<S, F, T> await(CompletableFuture<T> future) {
      return Program.join(future.thenApply(Result::<F, T>success));
    }

    private static <S> Release<S> noRelease() {
      return _ -> unit();
    }
  }

  // the acquisition in its own program, for Concurrent.parZip: uncancelable, like in use, but with
  // its own Poll, so its polled waits stop if it's cancelled
  Program<S, E, Acquisition<S, E, A>> forkAcquisition(Executor executor) {
    return Program.<S, E, Tuple2<A, Release<S>>>uncancelable(acquire).fork(executor).map(Acquisition::new);
  }

  // an acquisition running in its own program. Only its value is for Concurrent.parZip, once all
  // are acquired; the rest is for Resource
  static final class Acquisition<S, E, A> {

    private final Fiber<E, Tuple2<A, Release<S>>> fiber;

    private Acquisition(Fiber<E, Tuple2<A, Release<S>>> fiber) {
      this.fiber = fiber;
    }

    A value() {
      if (outcome() instanceof Outcome.Succeeded<E, Tuple2<A, Release<S>>>(var acquired)) {
        return acquired.first();
      }
      throw new IllegalStateException("not acquired");
    }

    private void cancel() {
      fiber.future().cancel(true);
    }

    private Outcome<E, Tuple2<A, Release<S>>> outcome() {
      return Fiber.outcomeOf(fiber.future());
    }
  }

  // waits for all the acquisitions, and then the values, with all the releases, or the failure once
  // the ones acquired are released. Only the wait can be cancelled, with the Poll of the use
  private static <S, E, R> Program<S, E, Tuple2<R, Release<S>>> awaitAll(
      Poll poll, List<Acquisition<S, E, ?>> acquisitions, Supplier<R> values) {
    return pipe(
        poll.apply(Resource.<S, E>awaitStop(acquisitions)).onCancel(cancelAndRelease(acquisitions)),
        _ -> suspend(() -> allOrRelease(acquisitions, values)));
  }

  // waits until all the acquisitions stop, however they end
  private static <S, F> Program<S, F, Unit> awaitStop(List<? extends Acquisition<?, ?, ?>> acquisitions) {
    Program<S, F, Unit> all = unit();
    for (var acquisition : acquisitions) {
      all = pipe(all, _ -> Program.join(acquisition.fiber.future().handle((_, _) -> Result.unit())));
    }
    return all;
  }

  // if the use is cancelled while waiting: stops all the acquisitions, and releases what they
  // acquired. All are cancelled before waiting for any of them, so one that can't stop yet doesn't
  // keep the others waiting
  private static <S, E> Program<S, Void, Unit> cancelAndRelease(List<Acquisition<S, E, ?>> acquisitions) {
    return pipe(
        task(() -> acquisitions.forEach(Acquisition::cancel)),
        _ -> awaitStop(acquisitions),
        _ -> suspend(() -> releaseAcquired(acquisitions, Outcome.canceled())));
  }

  // all the values, with all the releases, or the failure once the ones acquired are released. The
  // same exception can't be added as suppressed to itself, hence the comparison of references
  @SuppressWarnings("ReferenceEquality")
  private static <S, E, R> Program<S, E, Tuple2<R, Release<S>>> allOrRelease(
      List<Acquisition<S, E, ?>> acquisitions, Supplier<R> values) {
    List<Outcome<E, ?>> outcomes = acquisitions.stream().<Outcome<E, ?>>map(Acquisition::outcome).toList();
    if (outcomes.stream().allMatch(Outcome.Succeeded.class::isInstance)) {
      Release<S> release = _ -> unit();
      for (var acquisition : acquisitions) {
        // the last one is released first
        release = releaseOf(acquisition).andThen(release);
      }
      // the value is built with the finisher, which can throw, and then all are released
      var all = release;
      return releaseOnFailure(supply(() -> tuple(values.get(), all)), all);
    }
    outcomes.forEach(Resource::rethrowIfFatal);
    // an exception goes on rather than an error, which would hide it: the first one by position,
    // with the others as suppressed. If none threw, the first error by position
    Outcome<E, ?> failure = outcomes.stream()
        .filter(Outcome.Errored.class::isInstance)
        .findFirst()
        .orElseGet(() -> outcomes.stream()
            .filter(outcome -> !(outcome instanceof Outcome.Succeeded))
            .findFirst()
            .orElseThrow());
    if (failure instanceof Outcome.Errored<E, ?>(var first)) {
      for (var outcome : outcomes) {
        if (outcome instanceof Outcome.Errored<E, ?>(var other) && other != first) {
          first.addSuppressed(other);
        }
      }
    }
    return Program.<S, E, Tuple2<R, Release<S>>>suspend(() -> failWith(failure))
        .ensuring(releaseAcquired(acquisitions, failure));
  }

  private static <S> Release<S> releaseOf(Acquisition<S, ?, ?> acquisition) {
    return how -> releaseIfAcquired(acquisition.outcome(), how);
  }

  // releases the acquisitions that succeeded, the last one first
  private static <S, E> Program<S, Void, Unit> releaseAcquired(
      List<Acquisition<S, E, ?>> acquisitions, Outcome<?, ?> how) {
    Program<S, Void, Unit> release = unit();
    for (var acquisition : acquisitions) {
      release = releaseIfAcquired(acquisition.outcome(), how).ensuring(release);
    }
    return release;
  }

  private static void rethrowIfFatal(Outcome<?, ?> outcome) {
    if (outcome instanceof Outcome.Errored<?, ?>(var exception)) {
      Fatal.rethrowIfFatal(exception);
    }
  }

  private static <S> Program<S, Void, Unit> releaseIfAcquired(
      Outcome<?, ? extends Tuple2<?, Release<S>>> outcome, Outcome<?, ?> how) {
    return outcome instanceof Outcome.Succeeded<?, ? extends Tuple2<?, Release<S>>>(var acquired)
        ? suspend(() -> acquired.second().apply(how))
        : unit();
  }

  private static <S, E, T> Program<S, E, T> failWith(Outcome<E, ?> failure) {
    return switch (failure) {
      case Outcome.Failed<E, ?>(var error) -> failure(error);
      case Outcome.Errored<E, ?>(var exception) -> raise(() -> exception);
      case Outcome.Canceled<E, ?> _ -> raise(CancellationException::new);
      case Outcome.Succeeded<E, ?> _ -> throw new IllegalStateException("not a failure");
    };
  }

  // acquires with the given environment, and the release keeps it, so it runs with the same one.
  // The release is built lazily, like the acquisition, or a long chain of local would nest a Java
  // call for each step when it's released, and overflow the stack
  private <R> Program<R, E, Tuple2<A, Release<R>>> acquireWith(Poll poll, S environment) {
    return acquire.apply(poll).<R>provide(environment).map(ta -> {
      Release<S> release = ta.second();
      Release<R> provided = outcome -> suspend(() -> release.apply(outcome)).provide(environment);
      return tuple(ta.first(), provided);
    });
  }

  // if the program doesn't succeed, runs the release of the resource already acquired with that
  // outcome: the error, the exception or the cancellation, and then the failure goes on. Like
  // try-with-resources, an exception of the release is added as suppressed to the one of the program
  private static <S, E, T> Program<S, E, T> releaseOnFailure(Program<S, E, T> program, Release<S> release) {
    return program.onExit(outcome -> outcome instanceof Outcome.Succeeded ? unit() : release.apply(outcome));
  }

  // the acquisition is built when it runs, inside the region, so if building it throws, it's like
  // any other failure of the acquisition
  private static <S, E, A> Program<S, E, Tuple2<A, Release<S>>> acquire(
      Poll poll,
      Function<? super Poll, ? extends Program<S, E, A>> acquire,
      BiFunction<? super A, ? super Outcome<?, ?>, ? extends Program<S, Void, ?>> release) {
    return chain(
        suspend(() -> acquire.apply(poll)),
        a -> tuple(a, outcome -> release(a, outcome, release)));
  }

  // the release program is built when it runs, so if building it throws, it happens inside the
  // finalizer of use, like any other failure of the release
  private static <S, A> Program<S, Void, Unit> release(
      A value, Outcome<?, ?> outcome,
      BiFunction<? super A, ? super Outcome<?, ?>, ? extends Program<S, Void, ?>> release) {
    return suspend(() -> release.apply(value, outcome).discard());
  }

  // releases an acquired value, with the outcome of the program that used it, or of the
  // acquisition that failed after it
  @FunctionalInterface
  private interface Release<S> {

    Program<S, Void, Unit> apply(Outcome<?, ?> outcome);

    // this one first, and then the other, even if this one throws
    default Release<S> andThen(Release<S> other) {
      return outcome -> suspend(() -> apply(outcome))
          .ensuring(suspend(() -> other.apply(outcome)));
    }
  }
}
