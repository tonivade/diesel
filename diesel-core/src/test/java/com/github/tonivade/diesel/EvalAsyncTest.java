/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.ensuring;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Concurrent.fork;
import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.never;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.task;
import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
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
    assertThat(future.isCancelled()).isFalse();
  }

  @Test
  void aCancellationExceptionThrownByTheProgramIsNotACancellation() {
    var program = Program.<Void, Void, Integer>raise(CancellationException::new);

    var future = program.evalAsync();

    assertThatThrownBy(() -> future.get(5, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(CancellationException.class);
    assertThat(future.isCancelled()).isFalse();
  }

  @Test
  void theFutureCannotBeCompletedFromOutside() {
    var future = success(42).evalAsync();

    assertThat(future).isNotInstanceOf(CompletableFuture.class);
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

    assertThat(cancel(future)).isTrue();
    assertThat(future.isCancelled()).isTrue();

    // Run the queued task after cancellation: it must not execute the program.
    requireNonNull(queued.get()).run();

    assertThat(executed).hasValue(0);
    assertThat(future.isCancelled()).isTrue();
  }

  @Test
  void cancelStopsTheProgramAndWaitsForItsFinalizer() {
    var started = new CountDownLatch(1);
    var finalized = new AtomicBoolean();
    Program<Void, Void, Unit> program = ensuring(pipe(task(started::countDown), _ -> never()), task(() -> finalized.set(true)));

    var future = program.evalAsync();
    await(started);

    assertThat(cancel(future)).isTrue();

    // cancel only returns once the program has stopped, as the contract of Future requires
    assertThat(finalized).isTrue();
    assertThat(future.isDone()).isTrue();
    assertThat(future.isCancelled()).isTrue();
    assertThatThrownBy(future::get).isInstanceOf(CancellationException.class);
  }

  @Test
  void aFinalizerCanCancelItsOwnEvaluationWithoutWaitingForItself() throws Exception {
    var evaluation = new CompletableFuture<Future<Result<Void, Unit>>>();
    var cancelled = new CompletableFuture<Boolean>();
    Program<Void, Void, Unit> program = ensuring(
        task(() -> {}),
        task(() -> cancelled.complete(evaluation.join().cancel(true))));

    var future = program.evalAsync();
    evaluation.complete(future);

    assertThat(cancelled.get(5, TimeUnit.SECONDS)).isTrue();
  }

  @Test
  void cancellingFromAFinalizerOfAnotherCancelledProgramWaitsForTheEvaluation() throws Exception {
    var started = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var finalized = new AtomicBoolean();
    // its finalizer only ends when the test releases it
    Program<Void, Void, Unit> evaluated = ensuring(pipe(task(started::countDown), _ -> never()), task(() -> {
      await(release);
      finalized.set(true);
    }));
    var future = evaluated.evalAsync();
    await(started);
    var otherStarted = new CountDownLatch(1);
    var canceller = new AtomicReference<Thread>();
    var finalizedWhenCancelReturned = new CompletableFuture<Boolean>();
    // the other program is being cancelled when its finalizer runs, but it isn't the evaluation
    Program<Void, Void, Unit> other = ensuring(pipe(task(otherStarted::countDown), _ -> never()), task(() -> {
      canceller.set(Thread.currentThread());
      future.cancel(true);
      finalizedWhenCancelReturned.complete(finalized.get());
    }));

    var fiber = fork(other).evalOrElseThrow();
    await(otherStarted);
    // in another thread: it waits for the finalizer of the other program, which waits for cancel
    var otherCancelled = CompletableFuture.runAsync(() -> fiber.cancel().evalOrElseThrow());
    // released once cancel has returned, which is wrong, or is waiting for the evaluation to stop
    try {
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
      while (!finalizedWhenCancelReturned.isDone() && !isWaiting(canceller.get())) {
        if (System.nanoTime() >= deadline) {
          throw new AssertionError("cancel did not wait for the evaluation");
        }
        Thread.onSpinWait();
      }
    } finally {
      release.countDown();
    }

    assertThat(finalizedWhenCancelReturned.get(5, TimeUnit.SECONDS)).isTrue();
    assertThat(future.isCancelled()).isTrue();
    otherCancelled.get(5, TimeUnit.SECONDS);
  }

  @Test
  void aForkCanCancelTheEvaluationOfItsParentWithoutWaitingForItself() throws Exception {
    var evaluation = new CompletableFuture<Future<Result<Void, Unit>>>();
    var cancelled = new CompletableFuture<Boolean>();
    // the fork aborts the whole evaluation: if cancel waited for the program, it would wait for
    // the fork itself, forever
    Program<Void, Void, Unit> worker = task(() -> cancelled.complete(evaluation.join().cancel(true)));
    Program<Void, Void, Unit> program = pipe(fork(worker), _ -> never());

    var future = program.evalAsync();
    evaluation.complete(future);

    assertThat(cancelled.get(5, TimeUnit.SECONDS)).isTrue();
    assertThatThrownBy(() -> future.get(5, TimeUnit.SECONDS)).isInstanceOf(CancellationException.class);
    assertThat(future.isCancelled()).isTrue();
  }

  @Test
  void cancellingAProgramThatHasEndedReturnsFalseAndKeepsItsResult() throws Exception {
    var future = success(42).evalAsync();
    future.get(5, TimeUnit.SECONDS);

    assertThat(cancel(future)).isFalse();

    assertThat(future.isCancelled()).isFalse();
    assertThat(future.get()).isEqualTo(Result.success(42));
  }

  @Test
  void waitsForForksAndTheirFinalizersBeforeCompleting() throws Exception {
    var childStarted = new CountDownLatch(1);
    var childFinalized = new CountDownLatch(1);

    Program<Void, Void, Unit> child = ensuring(pipe(task(childStarted::countDown), _ -> never()), task(childFinalized::countDown));

    // The parent finishes normally while its child is still running.
    Program<Void, Void, Unit> parent = pipe(fork(child), _ -> task(() -> await(childStarted)));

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
    assertThat(future.isCancelled()).isFalse();
    assertThatThrownBy(future::get)
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(RejectedExecutionException.class);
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

  @Test
  void unlikeEvalItCancelsTheForksStillRunningWhenTheProgramFinishes() {
    var evalStopped = runLeavingAForkRunning(Program::evalOrElseThrow);
    var evalAsyncStopped = runLeavingAForkRunning(program -> getWithin(program.evalAsync()).getOrElseThrow());

    // with eval the fork has no parent, so it keeps running after the program finishes
    assertThat(evalStopped).isFalse();
    assertThat(evalAsyncStopped).isTrue();
  }

  @Test
  void anEvaluationStartedByAProgramIsNotCancelledWithIt() throws Exception {
    var started = new CountDownLatch(1);
    var stored = new CountDownLatch(1);
    var finalized = new CountDownLatch(1);
    var evaluation = new AtomicReference<Future<Result<Void, Unit>>>();
    Program<Void, Void, Unit> evaluated = ensuring(pipe(task(started::countDown), _ -> never()), task(finalized::countDown));
    Program<Void, Void, Unit> caller = pipe(
        task(() -> evaluation.set(evaluated.evalAsync())),
        _ -> task(stored::countDown),
        _ -> never());

    var fiber = fork(caller).evalOrElseThrow();
    await(started);
    await(stored);
    fiber.cancel().timeout(Delay.ofSeconds(5)).evalOrElseThrow();

    // the caller has stopped, but the evaluation it started keeps running
    var future = requireNonNull(evaluation.get());
    assertThat(future.isDone()).isFalse();
    assertThat(finalized.getCount()).isOne();

    assertThat(cancel(future)).isTrue();

    assertThat(finalized.getCount()).isZero();
    assertThatThrownBy(future::get).isInstanceOf(CancellationException.class);
  }

  // runs a program that forks a child and finishes while the child is still running, and returns
  // whether the child had been stopped when the evaluation returned
  private static boolean runLeavingAForkRunning(Function<Program<Void, Void, Fiber<Void, Unit>>, Fiber<Void, Unit>> evaluation) {
    var started = new CountDownLatch(1);
    var stopped = new AtomicBoolean();
    Program<Void, Void, Unit> child = ensuring(pipe(task(started::countDown), _ -> never()), task(() -> stopped.set(true)));
    Program<Void, Void, Fiber<Void, Unit>> program = pipe(fork(child), fiber -> pipe(task(() -> await(started)), _ -> success(fiber)));

    var fiber = evaluation.apply(program);
    var result = stopped.get();
    fiber.cancel().timeout(Delay.ofSeconds(5)).evalOrElseThrow();
    return result;
  }

  private static <T> T getWithin(Future<T> future) {
    try {
      return future.get(5, TimeUnit.SECONDS);
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  // cancel waits for the program and can't be interrupted: it runs in another thread, so a test
  // that hangs fails instead of blocking the build
  private static boolean cancel(Future<?> future) {
    return within(() -> future.cancel(true));
  }

  private static <T> T within(Supplier<T> action) {
    return getWithin(CompletableFuture.supplyAsync(action));
  }

  private static boolean isWaiting(@Nullable Thread thread) {
    return thread != null && thread.getState() == Thread.State.WAITING;
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(5, TimeUnit.SECONDS)) {
        throw new AssertionError("the latch was never released");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AssertionError(e);
    }
  }
}
