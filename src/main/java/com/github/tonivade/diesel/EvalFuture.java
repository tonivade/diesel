/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static java.util.Objects.requireNonNull;

import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * The future returned by {@link Program#evalAsync}: a {@link Future}, and not the
 * {@link CancelableFuture} itself, so it can't be completed from outside, even with a cast.
 *
 * <p>{@link #cancel} waits until the program has stopped, so it keeps the contract of
 * {@link Future}: when it returns, the future is done, and it only returns {@code true} if the
 * program ended as cancelled.
 */
final class EvalFuture<E, T> implements Future<Result<E, T>> {

  private final CancelableFuture<Result<E, T>> future;

  EvalFuture(CancelableFuture<Result<E, T>> future) {
    this.future = requireNonNull(future);
  }

  /**
   * Calls the callback with the outcome of the program when it ends, see
   * {@link Program#evalAsyncOutcome(Object, Executor, Consumer)}.
   */
  static <E, T> EvalFuture<E, T> notifying(
      CancelableFuture<Result<E, T>> future, Consumer<? super Outcome<E, T>> callback) {
    // registered once the program has been started: if the executor rejected it, the future is
    // already completed, and the callback runs right away, in the calling thread
    var _ = future.whenComplete((_, _) -> notify(callback, Fiber.outcomeOf(future)));
    return new EvalFuture<>(future);
  }

  private static <E, T> void notify(Consumer<? super Outcome<E, T>> callback, Outcome<E, T> outcome) {
    try {
      callback.accept(outcome);
    } catch (Throwable error) {
      // otherwise whenComplete would keep it in a future that nobody reads
      var thread = Thread.currentThread();
      thread.getUncaughtExceptionHandler().uncaughtException(thread, error);
    }
  }

  @Override
  public boolean cancel(boolean mayInterruptIfRunning) {
    if (future.isDone()) {
      return false;
    }
    future.cancel(true);
    if (CancelToken.current().isCancelled()) {
      // called from the evaluation itself, like from one of its forks, or from a program that is
      // being cancelled too: waiting for the program would wait for the caller, forever
      return true;
    }
    // the program only stops once it has run its finalizers
    future.handle((_, _) -> null).join();
    // false if it ended before it observed the cancellation
    return isCancelled();
  }

  @Override
  public boolean isCancelled() {
    // not future.isCancelled(): that is true too if the program threw a CancellationException
    return future.isDone() && future.wasCancelled();
  }

  @Override
  public boolean isDone() {
    return future.isDone();
  }

  @Override
  public Result<E, T> get() throws InterruptedException, ExecutionException {
    try {
      return future.get();
    } catch (CancellationException e) {
      throw cancellation(e);
    }
  }

  @Override
  public Result<E, T> get(long timeout, TimeUnit unit)
      throws InterruptedException, ExecutionException, TimeoutException {
    try {
      return future.get(timeout, unit);
    } catch (CancellationException e) {
      throw cancellation(e);
    }
  }

  // a CancellationException thrown by the program is an exception like any other
  private ExecutionException cancellation(CancellationException e) throws CancellationException {
    if (future.wasCancelled()) {
      throw new CancellationException("the program was cancelled");
    }
    return new ExecutionException(e);
  }

  @Override
  public String toString() {
    return "EvalFuture(" + (future.isDone() ? "done" : "running") + ")";
  }
}
