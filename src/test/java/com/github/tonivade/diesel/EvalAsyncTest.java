/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.never;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.task;
import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS)
class EvalAsyncTest {

  @Test
  void evaluatesTheProgramAsynchronously() throws Exception {
    var future = success(42).evalAsync();

    assertThat(future.get(5, TimeUnit.SECONDS))
        .isEqualTo(Result.success(42));
  }

  @Test
  void returnsTypedFailuresAsResults() throws Exception {
    var future = failure("error").evalAsync();

    assertThat(future.get(5, TimeUnit.SECONDS))
        .isEqualTo(Result.failure("error"));
  }

  @Test
  void completesExceptionallyWhenTheProgramThrows() {
    var program = Program.<Void, Void, Integer>raise(IllegalStateException::new);

    var future = program.evalAsync();

    assertThatThrownBy(() -> future.get(5, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(IllegalStateException.class);
  }

  @Test
  void usesTheProvidedExecutor() throws Exception {
    var executed = new AtomicInteger();

    Executor executor = command -> {
      executed.incrementAndGet();
      command.run();
    };

    var future = success(42).evalAsync(null, executor);

    assertThat(future.get(5, TimeUnit.SECONDS))
        .isEqualTo(Result.success(42));
    assertThat(executed).hasValue(1);
  }

  @Test
  void cancellationBeforeStartingPreventsTheProgramFromRunning() {
    var executed = new AtomicInteger();
    var queued = new AtomicReference<Runnable>();

    Executor executor = queued::set;

    var program = task(executed::incrementAndGet);
    var future = program.evalAsync(null, executor);

    assertThat(future.cancel(true)).isTrue();
    assertThat(future).isCancelled();

    // Run the queued task after cancellation: it must not execute the program.
    requireNonNull(queued.get()).run();

    assertThat(executed).hasValue(0);
    assertThat(future).isCancelled();
  }

  @Test
  void cancellationStopsTheProgramAndRunsItsFinalizer() throws Exception {
    var started = new CountDownLatch(1);
    var finalized = new CountDownLatch(1);
    var executor = Executors.newSingleThreadExecutor();

    try {
      var program = task(started::countDown)
          .andThen(never())
          .ensuring(task(finalized::countDown));

      var future = program.evalAsync(null, executor);

      assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

      assertThat(future.cancel(true)).isTrue();

      assertThatThrownBy(() -> future.get(5, TimeUnit.SECONDS))
          .isInstanceOf(CancellationException.class);

      assertThat(finalized.await(5, TimeUnit.SECONDS)).isTrue();
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void waitsForForksAndTheirFinalizersBeforeCompleting() throws Exception {
    var childStarted = new CountDownLatch(1);
    var childFinalized = new CountDownLatch(1);

    var child = task(childStarted::countDown)
        .andThen(never())
        .ensuring(task(childFinalized::countDown));

    // The parent finishes normally while its child is still running.
    var parent = child.fork()
        .andThen(task(() -> await(childStarted)));

    var future = parent.evalAsync();

    assertThat(future.get(5, TimeUnit.SECONDS))
        .isEqualTo(Result.unit());

    // runForked must cancel and await the child before completing the future.
    assertThat(childFinalized.getCount()).isZero();
  }

  @Test
  void completesExceptionallyWhenExecutorRejects() {
    Executor rejecting = _ -> {
      throw new RejectedExecutionException();
    };

    var future = success(42).evalAsync(null, rejecting);

    assertThat(future.isDone()).isTrue();
    assertThat(future.isCompletedExceptionally()).isTrue();
    assertThat(future.isCancelled()).isFalse();
    assertThatThrownBy(future::join)
      .isInstanceOf(CompletionException.class)
      .cause().isInstanceOf(RejectedExecutionException.class);
  }

  @Test
  void evaluatesTheProgramWithTheProvidedState() throws Exception {
    var program = Program.<String, Void, String>access(state -> state);

    var future = program.evalAsync("diesel");

    assertThat(future.get(5, TimeUnit.SECONDS))
        .isEqualTo(Result.success("diesel"));
  }

  @Test
  void executesOnAnotherThreadWithDefaultExecutor() throws Exception {
    var caller = Thread.currentThread();
    var executed = new AtomicReference<Thread>();

    var program = task(() -> executed.set(Thread.currentThread()));

    var future = program.evalAsync();

    assertThat(future.get(5, TimeUnit.SECONDS))
        .isEqualTo(Result.unit());
    assertThat(executed.get())
        .isNotSameAs(caller);
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(5, TimeUnit.SECONDS)) {
        throw new AssertionError("the child never started");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AssertionError(e);
    }
  }
}
