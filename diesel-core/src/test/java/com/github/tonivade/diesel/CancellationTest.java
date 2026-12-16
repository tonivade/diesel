/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.bracket;
import static com.github.tonivade.diesel.Combine.catchAll;
import static com.github.tonivade.diesel.Combine.delayed;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Combine.recover;
import static com.github.tonivade.diesel.Concurrent.either;
import static com.github.tonivade.diesel.Concurrent.parAll;
import static com.github.tonivade.diesel.Concurrent.parAny;
import static com.github.tonivade.diesel.Concurrent.parSequence;
import static com.github.tonivade.diesel.Concurrent.parZip;
import static com.github.tonivade.diesel.Concurrent.race;
import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.raise;
import static com.github.tonivade.diesel.Program.sleep;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.suspend;
import static com.github.tonivade.diesel.Program.task;
import static com.github.tonivade.diesel.Program.uncancelable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tonivade.diesel.internal.DelayScheduler;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The tests don't depend on timing: the programs that must be cancelled never complete on their
 * own, so a broken cancellation makes the test hang until the timeout instead of passing by luck,
 * and the failing programs only fail once all of them have started.
 *
 * <p>The cancelled programs have stopped, finalizers included, when the combinators return, so
 * the side effects can be checked right after evaluating the program.
 */
@Timeout(value = 10, unit = TimeUnit.SECONDS)
class CancellationTest {

  private static final Delay LONG_DELAY = Delay.ofMinutes(30);

  private final AtomicInteger executed = new AtomicInteger();
  private final AtomicInteger released = new AtomicInteger();
  private final AtomicInteger started = new AtomicInteger();
  private final CompletableFuture<Result<String, Unit>> allStarted = new CompletableFuture<>();
  private int expected;
  // keeps a program waiting until the test opens it
  private final CompletableFuture<Result<String, Unit>> gate = new CompletableFuture<>();

  @Test
  void parZipCancelsTheOtherProgramsOnFailure() {
    var result = parZip(blocked(), failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(1);
  }

  @Test
  void parAllCancelsTheOtherProgramsOnFailure() {
    var result = parAll(blocked(), blocked(), failingWhenStarted(2)).eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(2);
  }

  @Test
  void parSequenceCancelsTheOtherProgramsOnFailure() {
    var result = parSequence(blocked(), blocked(), failingWhenStarted(2)).eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(2);
  }

  @Test
  void eitherCancelsTheLoser() {
    var winner = whenStarted(1).andThen(success("winner"));

    var result = either(blocked(), winner).eval();

    assertThat(result).isEqualTo(Result.success(Either.right("winner")));
    assertThat(released).hasValue(1);
  }

  @Test
  void raceCancelsTheLoser() {
    var winner = whenStarted(1).andThen(success("winner"));

    var result = race(blocked(), winner).eval();

    assertThat(result).isEqualTo(Result.success(Either.right("winner")));
    assertThat(released).hasValue(1);
  }

  @Test
  void parAnyCancelsTheOtherProgramsOnSuccess() {
    var winner = whenStarted(2).discard();

    var result = parAny(blocked(), blocked(), winner).eval();

    assertThat(result).isEqualTo(Result.unit());
    assertThat(released).hasValue(2);
  }

  @Test
  void timeoutCancelsTheProgram() {
    var program = blocked().timeout(Delay.ofMillis(50));

    assertThatThrownBy(program::eval).isInstanceOf(TimeoutException.class);
    // the timeout may expire before the program starts, but a started program is always released
    assertThat(released).hasValue(started.get());
  }

  @Test
  void cancellingAForkedProgramStopsIt() {
    expected = 1;
    var fiber = blocked().fork().evalOrElseThrow();
    allStarted.join();

    fiber.cancel().evalOrElseThrow();

    assertThat(fiber.poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(released).hasValue(1);
  }

  @Test
  void cancellationPropagatesToNestedForks() {
    var nested = parZip(blocked(), blocked(), (_, _) -> "done");

    var result = parZip(nested, failingWhenStarted(2), (_, _) -> "done").eval();

    // the nested programs have stopped too when the outer parZip returns
    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(2);
  }

  @Test
  void catchAllDoesNotStopACancellation() {
    var program = start().andThen(never())
        .catchAll(_ -> run(executed::incrementAndGet))
        .ensuring(finalizer(released::incrementAndGet));

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(executed).hasValue(0);
    assertThat(released).hasValue(1);
  }

  @Test
  void finalizerCannotBeCancelled() {
    var finalizer = delayed(Delay.ofMillis(50), finalizer(released::incrementAndGet));
    var program = start().andThen(never()).ensuring(finalizer);

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(1);
  }

  @Test
  void finalizerThatForksCannotBeCancelled() {
    // timeout forks the program and a sleep
    var finalizer = Program.<Void, Void>sleep(Delay.ofMillis(50))
        .timeout(Delay.ofSeconds(5))
        .andThen(finalizer(released::incrementAndGet));
    var program = start().andThen(never()).ensuring(finalizer);

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(1);
  }

  @Test
  void finalizerThatRunsInParallelCannotBeCancelled() {
    var finalizer = parAll(finalizer(released::incrementAndGet), finalizer(released::incrementAndGet));
    var program = start().andThen(never()).ensuring(finalizer);

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(2);
  }

  @Test
  void finalizerCanRecoverFromAnExceptionWhenCancelled() {
    var finalizer = catchAll(
        raise(IllegalStateException::new),
        _ -> finalizer(released::incrementAndGet));
    var program = start().andThen(never()).ensuring(finalizer);

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(1);
  }

  @Test
  void joiningACancelledForkIsAnOrdinaryException() {
    // the program that joins is not cancelled, so it can recover from it
    var program = never().fork()
        .flatMap(fork -> fork.<Void, String>cancel().andThen(fork.join()))
        .map(_ -> "joined")
        .catchAll(_ -> success("recovered"));

    var result = program.eval();

    assertThat(result).isEqualTo(Result.success("recovered"));
  }

  @Test
  void rejectedForkDoesNotBlockTheCancellation() throws Exception {
    expected = 1;
    var error = new AtomicReference<Throwable>();
    Executor rejecting = _ -> {
      throw new RejectedExecutionException();
    };
    var program = never().fork(rejecting)
        .flatMap(rejected -> run(() -> error.set(rejected.future().exceptionNow())).andThen(start()).andThen(never()));

    var fiber = program.fork().evalOrElseThrow();
    allStarted.get(5, TimeUnit.SECONDS);
    fiber.<Void, Void>cancel().evalOrElseThrow();

    // a regression would make cancel wait forever, and the timeout of the class makes it fail
    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(error.get()).isInstanceOf(RejectedExecutionException.class);
  }

  @Test
  void parAllCancelsTheStartedProgramsWhenTheExecutorRejectsOne() {
    expected = 1;
    var program = parAll(rejectingAfterTheFirst(), blocked(), blocked());

    assertThatThrownBy(program::eval).isInstanceOf(RejectedExecutionException.class);
    assertThat(released).hasValue(1);
  }

  @Test
  void parZipCancelsTheStartedProgramsWhenTheExecutorRejectsOne() {
    expected = 1;
    var program = parZip(blocked(), blocked(), (_, _) -> "done", rejectingAfterTheFirst());

    assertThatThrownBy(program::eval).isInstanceOf(RejectedExecutionException.class);
    assertThat(released).hasValue(1);
  }

  @Test
  void bracketReleasesTheResourceWhenCancelled() {
    var program = bracket(
        success("resource"),
        _ -> start().andThen(never()),
        _ -> task(released::incrementAndGet));

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(1);
  }

  @Test
  void bracketFullCanCancelAPolledWaitInTheAcquisition() {
    var used = new AtomicInteger();
    var program = Combine.<Void, String, String, String>bracketFull(
        poll -> poll.apply(pipe(start(), _ -> Program.never())),
        _ -> pipe(task(used::incrementAndGet), _ -> success("used")),
        _ -> task(released::incrementAndGet));

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(used).hasValue(0);
    assertThat(released).hasValue(0); // nothing was acquired, so nothing is released
  }

  @Test
  void bracketFullReleasesWhenCancelledAfterThePolledWait() {
    var program = Combine.<Void, String, String, String>bracketFull(
        poll -> pipe(
            poll.apply(success("permit")),
            _ -> start(),
            _ -> success("resource")),
        _ -> Program.never(),
        _ -> task(released::incrementAndGet));

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(1);
  }

  @Test
  void bracketReleasesTheResourceWhenUseThrows() {
    var program = Combine.<Void, String, String, Unit>bracket(
        success("resource"),
        _ -> Program.raise(IllegalStateException::new),
        _ -> task(released::incrementAndGet));

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(released).hasValue(1);
  }

  @Test
  void ensuringRunsTheFinalizerWhenThrows() {
    var program = Program.<Void, String, Unit>raise(IllegalStateException::new)
        .ensuring(finalizer(released::incrementAndGet));

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(released).hasValue(1);
  }

  @Test
  void programsNotCancelledAreNotAffected() {
    var program = run(executed::incrementAndGet).ensuring(finalizer(released::incrementAndGet));

    var result = parZip(program, program, (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.success("done"));
    assertThat(executed).hasValue(2);
    assertThat(released).hasValue(2);
  }

  @Test
  void uncancelableIsNotNested() {
    var program = run(executed::incrementAndGet).uncancelable();

    assertThat(program.uncancelable()).isSameAs(program);
  }

  @Test
  void uncancelableDefersTheCancellation() throws Exception {
    expected = 1;
    var after = new AtomicInteger();
    var program = start().andThen(Program.join(gate)).andThen(run(executed::incrementAndGet))
        .uncancelable()
        .andThen(run(after::incrementAndGet));

    var future = program.fork().evalOrElseThrow().future();
    allStarted.get(5, TimeUnit.SECONDS);
    future.cancel(true);
    gate.complete(Result.unit());

    // the uncancelable part runs to completion, and the cancellation stops the program right after
    assertThatThrownBy(() -> future.get(5, TimeUnit.SECONDS)).isInstanceOf(CancellationException.class);
    assertThat(executed).hasValue(1);
    assertThat(after).hasValue(0);
  }

  @Test
  void combinatorsWaitForUncancelablePrograms() throws Exception {
    var failed = new CompletableFuture<Unit>();
    var program = start().andThen(Program.join(gate)).andThen(run(executed::incrementAndGet)).uncancelable();
    var failing = whenStarted(1).andThen(run(() -> failed.complete(Unit.unit()))).andThen(failure("error"));

    var future = parZip(program, failing, (_, _) -> "done").fork().evalOrElseThrow().future();
    failed.get(5, TimeUnit.SECONDS);

    // parZip can't complete while the uncancelable program is still running
    assertThatThrownBy(() -> future.get(200, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
    gate.complete(Result.unit());
    assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo(Result.failure("error"));
    assertThat(executed).hasValue(1);
  }

  @Test
  void forksInsideUncancelableAreNotCancelled() throws Exception {
    var forked = new CompletableFuture<CancelableFuture<Result<String, Unit>>>();
    var child = Program.<Void, String, Unit>join(gate).andThen(run(executed::incrementAndGet));
    var program = child.fork().flatMap(f -> run(() -> forked.complete(f.future()))).uncancelable()
        .andThen(start()).andThen(never());

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    // the parent has been cancelled, but the fork it started in the uncancelable part is still running
    var fork = forked.get(5, TimeUnit.SECONDS);
    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(fork.isDone()).isFalse();
    gate.complete(Result.unit());
    assertThat(fork.get(5, TimeUnit.SECONDS)).isEqualTo(Result.unit());
    assertThat(executed).hasValue(1);
  }

  @Test
  void onCancelRunsWhenTheProgramIsCancelled() {
    var program = start().andThen(never()).onCancel(finalizer(released::incrementAndGet));

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(1);
  }

  @Test
  void onCancelDoesNotRunWhenTheProgramCompletes() {
    var program = run(executed::incrementAndGet).onCancel(finalizer(released::incrementAndGet));

    var result = program.eval();

    assertThat(result).isEqualTo(Result.unit());
    assertThat(executed).hasValue(1);
    assertThat(released).hasValue(0);
  }

  @Test
  void onCancelDoesNotRunWhenTheProgramFails() {
    var program = Program.<Void, String, Unit>failure("error").onCancel(finalizer(released::incrementAndGet));

    var result = program.eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(0);
  }

  @Test
  void onCancelDoesNotRunWhenTheProgramThrows() {
    var program = Program.<Void, String, Unit>raise(IllegalStateException::new)
        .onCancel(finalizer(released::incrementAndGet));

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(released).hasValue(0);
  }

  @Test
  void onCancelDoesNotRunWhenJoiningACancelledFork() {
    // the program that joins is not cancelled, the fork is
    var program = never().fork()
        .flatMap(fork -> fork.<Void, String>cancel().andThen(fork.join()))
        .onCancel(finalizer(released::incrementAndGet))
        .map(_ -> "joined")
        .catchAll(_ -> success("recovered"));

    var result = program.eval();

    assertThat(result).isEqualTo(Result.success("recovered"));
    assertThat(released).hasValue(0);
  }

  @Test
  void onCancelFinalizerCannotBeCancelled() {
    var finalizer = delayed(Delay.ofMillis(50), finalizer(released::incrementAndGet));
    var program = start().andThen(never()).onCancel(finalizer);

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(1);
  }

  @Test
  void onCancelRunsTogetherWithEnsuring() {
    var program = start().andThen(never())
        .onCancel(finalizer(released::incrementAndGet))
        .ensuring(finalizer(executed::incrementAndGet));

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(1);
    assertThat(executed).hasValue(1);
  }

  @Test
  void asyncCancelableStopsTheOperationWhenCancelled() throws Exception {
    var scheduler = Executors.newSingleThreadScheduledExecutor();
    try {
      var scheduled = new CompletableFuture<ScheduledFuture<?>>();
      var operation = Program.<Void, String, String>asyncCancelable((_, future) -> {
        var task = scheduler.schedule(() -> future.complete(Result.success("late")), 1, TimeUnit.HOURS);
        scheduled.complete(task);
        signalStarted();
        return finalizer(() -> task.cancel(false));
      });

      var result = parZip(operation, failingWhenStarted(1), (_, _) -> "done").eval();

      assertThat(result).isEqualTo(Result.failure("error"));
      assertThat(scheduled.get(5, TimeUnit.SECONDS).isCancelled()).isTrue();
    } finally {
      scheduler.shutdownNow();
    }
  }

  @Test
  void asyncCancelableDoesNotRunTheCancelerWhenTheOperationCompletes() {
    var operation = Program.<Void, String, String>asyncCancelable((_, future) -> {
      future.complete(Result.success("done"));
      return finalizer(released::incrementAndGet);
    });

    var result = operation.eval();

    assertThat(result).isEqualTo(Result.success("done"));
    assertThat(released).hasValue(0);
  }

  @Test
  void asyncCancelableDoesNotRunTheCancelerWhenTheOperationFails() {
    var failing = Program.<Void, String, String>asyncCancelable((_, future) -> {
      future.complete(Result.failure("error"));
      return finalizer(released::incrementAndGet);
    });
    var throwing = Program.<Void, String, String>asyncCancelable((_, future) -> {
      future.completeExceptionally(new IllegalStateException());
      return finalizer(released::incrementAndGet);
    });

    assertThat(failing.eval()).isEqualTo(Result.failure("error"));
    assertThatThrownBy(throwing::eval).isInstanceOf(IllegalStateException.class);
    assertThat(released).hasValue(0);
  }

  @Test
  void asyncCancelableCancelerCannotBeCancelled() {
    var canceler = delayed(Delay.ofMillis(50), finalizer(released::incrementAndGet));
    var operation = Program.<Void, String, String>asyncCancelable((_, _) -> {
      signalStarted();
      return canceler;
    });

    var result = parZip(operation, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(1);
  }

  @Test
  void asyncCancelableWaitsForTheOperationInAnUncancelableRegion() throws Exception {
    expected = 1;
    var operation = Program.<Void, String, Unit>asyncCancelable((_, future) -> {
      var _ = gate.whenComplete((_, _) -> future.complete(Result.unit()));
      signalStarted();
      return finalizer(released::incrementAndGet);
    });
    var program = operation.andThen(run(executed::incrementAndGet)).uncancelable();

    var future = program.fork().evalOrElseThrow().future();
    allStarted.get(5, TimeUnit.SECONDS);
    future.cancel(true);
    gate.complete(Result.unit());

    // the operation isn't cancelled, the region waits for it instead. The whole program is the
    // region, so there is no step left where the cancellation could stop it: it completes normally
    assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo(Result.unit());
    assertThat(executed).hasValue(1);
    assertThat(released).hasValue(0);
  }

  @Test
  void cancelledForkWaitingForAQueuedForkCompletes() throws Exception {
    var executor = Executors.newSingleThreadExecutor();
    try {
      // the child is queued behind the parent, on the only thread of the executor
      var parent = never().fork(executor).flatMap(_ -> start()).andThen(never());
      expected = 1;

      var fiber = parent.fork(executor).evalOrElseThrow();
      allStarted.get(5, TimeUnit.SECONDS);
      fiber.<Void, Void>cancel().evalOrElseThrow();

      assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void forkCancelledBeforeItStartsNeverRuns() throws Exception {
    var executor = Executors.newSingleThreadExecutor();
    try {
      var busy = new CompletableFuture<Unit>();
      executor.execute(busy::join);

      var future = run(executed::incrementAndGet).fork(executor).evalOrElseThrow().future();
      future.cancel(true);

      // completes right away, while the program is still queued
      assertThatThrownBy(() -> future.get(5, TimeUnit.SECONDS)).isInstanceOf(CancellationException.class);
      busy.complete(Unit.unit());
      CompletableFuture.runAsync(() -> {}, executor).get(5, TimeUnit.SECONDS);
      assertThat(executed).hasValue(0);
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void bracketReleasesTheResourceWhenTheUseFunctionThrows() {
    Program<Void, String, String> program = bracket(
        success("resource"),
        _ -> {
          throw new IllegalStateException();
        },
        _ -> task(released::incrementAndGet));

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(released).hasValue(1);
  }

  @Test
  void cancellingASleepRemovesItsDelay() throws Exception {
    var fiber = sleep(Delay.ofHours(1)).fork().evalOrElseThrow();
    awaitLongDelays(1);
    fiber.<Void, Void>cancel().evalOrElseThrow();

    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(DelayScheduler.pendingLongerThan(LONG_DELAY)).isZero();
  }

  @Test
  void sleepingForeverCanBeCancelled() throws Exception {
    // a sleep of Delay.MAX never expires: it waits until it's cancelled
    var fiber = sleep(Delay.MAX).fork().evalOrElseThrow();
    fiber.<Void, Void>cancel().evalOrElseThrow();

    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
  }

  @Test
  void timeoutRemovesItsDelayWhenTheProgramFinishesFirst() {
    var result = success("done").timeout(Delay.ofHours(1)).eval();

    // the sleep of the timeout has been cancelled, it doesn't wait an hour to expire
    assertThat(result).isEqualTo(Result.success("done"));
    assertThat(DelayScheduler.pendingLongerThan(LONG_DELAY)).isZero();
  }

  @Test
  void pollMakesTheWaitCancelable() {
    var after = new AtomicInteger();
    var program = uncancelable(poll -> run(executed::incrementAndGet)
        .andThen(start())
        .andThen(poll.apply(never()))
        .andThen(run(after::incrementAndGet)));

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(executed).hasValue(1);
    assertThat(after).hasValue(0);
  }

  @Test
  void cancellationRequestedBeforeThePollStopsAtThePoll() throws Exception {
    expected = 1;
    var inPoll = new AtomicInteger();
    var after = new AtomicInteger();
    var program = uncancelable(poll -> start()
        .andThen(Program.join(gate))
        .andThen(run(executed::incrementAndGet))
        .andThen(poll.apply(run(inPoll::incrementAndGet)))
        .andThen(run(after::incrementAndGet)));

    var future = program.fork().evalOrElseThrow().future();
    allStarted.get(5, TimeUnit.SECONDS);
    future.cancel(true);
    gate.complete(Result.unit());

    assertThatThrownBy(() -> future.get(5, TimeUnit.SECONDS)).isInstanceOf(CancellationException.class);
    assertThat(executed).hasValue(1);
    assertThat(inPoll).hasValue(0);
    assertThat(after).hasValue(0);
  }

  @Test
  void theMaskIsRestoredAfterThePoll() throws Exception {
    expected = 1;
    var after = new AtomicInteger();
    var program = uncancelable(poll -> poll.apply(run(executed::incrementAndGet))
        .andThen(start())
        .andThen(Program.join(gate))
        .andThen(run(after::incrementAndGet)));

    var future = program.fork().evalOrElseThrow().future();
    allStarted.get(5, TimeUnit.SECONDS);
    future.cancel(true);
    gate.complete(Result.unit());

    assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo(Result.unit());
    assertThat(after).hasValue(1);
  }

  @Test
  void aPollOnlyOpensItsOwnRegion() throws Exception {
    expected = 1;
    var program = Program.uncancelable(_ ->
        uncancelable(inner -> inner.apply(
            start().andThen(Program.join(gate)).andThen(run(executed::incrementAndGet)))));

    var future = program.fork().evalOrElseThrow().future();
    allStarted.get(5, TimeUnit.SECONDS);
    future.cancel(true);
    gate.complete(Result.unit());

    assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo(Result.unit());
    assertThat(executed).hasValue(1);
  }

  @Test
  void anUncancelableInsideAPollStaysUncancelable() throws Exception {
    expected = 1;
    var inner = start()
        .andThen(Program.join(gate))
        .andThen(run(executed::incrementAndGet))
        .uncancelable();
    var program = uncancelable(poll ->
        poll.apply(inner.andThen(never())));

    var future = program.fork().evalOrElseThrow().future();
    allStarted.get(5, TimeUnit.SECONDS);
    future.cancel(true);
    gate.complete(Result.unit());

    assertThatThrownBy(() -> future.get(5, TimeUnit.SECONDS)).isInstanceOf(CancellationException.class);
    assertThat(executed).hasValue(1);
  }

  @Test
  void theMaskIsRestoredWhenThePollThrows() throws Exception {
    expected = 1;
    var program = uncancelable(poll ->
        poll.apply(Program.<Void, String, Unit>raise(IllegalStateException::new))
            .catchAll(_ -> Program.unit())
            .andThen(start())
            .andThen(Program.join(gate))
            .andThen(run(executed::incrementAndGet)));

    var future = program.fork().evalOrElseThrow().future();
    allStarted.get(5, TimeUnit.SECONDS);
    future.cancel(true);
    gate.complete(Result.unit());

    assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo(Result.unit());
    assertThat(executed).hasValue(1);
  }

  @Test
  void theMaskIsRestoredWhenThePollFails() throws Exception {
    expected = 1;
    var program = Program.<Void, String, Unit>uncancelable(poll ->
        recover(poll.apply(Program.<Void, String, Unit>failure("e")), _ -> Program.<Void, String>unit())
            .andThen(start())
            .andThen(Program.join(gate))
            .andThen(run(executed::incrementAndGet)));

    var future = program.fork().evalOrElseThrow().future();
    allStarted.get(5, TimeUnit.SECONDS);
    future.cancel(true);
    gate.complete(Result.unit());

    assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo(Result.unit());
    assertThat(executed).hasValue(1);
  }

  @Test
  void finalizersInsideThePollRunWhenCancelled() {
    var program = uncancelable(poll -> poll.apply(
        start().andThen(never()).ensuring(finalizer(released::incrementAndGet))));

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(1);
  }

  @Test
  void onCancelInsideThePollRunsWhenCancelled() {
    var program = uncancelable(poll -> poll.apply(
        start().andThen(never()).onCancel(finalizer(released::incrementAndGet))));

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(1);
  }

  @Test
  void onCancelOutsideThePollInsideTheRegionRunsWhenThePollIsCancelled() {
    // the cancellation of the polled program unwinds through the onCancel installed in the region,
    // like the release of a bracket, so the finalizer runs
    var program = uncancelable(poll ->
        poll.apply(start().andThen(never())).onCancel(finalizer(released::incrementAndGet)));

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(released).hasValue(1);
  }

  @Test
  void theCancellationOfAJoinedFiberIsErroredEvenIfTheProgramIsAlsoCancelled() throws Exception {
    var outcome = new AtomicReference<Outcome<String, Unit>>();
    var ready = new CompletableFuture<Void>();
    var proceed = new CompletableFuture<Void>();
    // in an uncancelable region, so the cancellation of the program doesn't stop it before the
    // cancellation of the joined fiber reaches onExit
    var program = Program.<Void, String, Unit>uncancelable(_ -> pipe(
        Program.<Void, String, Unit>never().fork(),
        inner -> inner.<Void, String>cancel()
            .andThen(run(() -> {
              ready.complete(null);
              proceed.join();
            }))
            .andThen(inner.join())
            .onExit(o -> finalizer(() -> outcome.set(o)))));

    var fiber = program.fork().evalOrElseThrow();
    ready.get(5, TimeUnit.SECONDS);
    // the program is cancelled before it joins the fiber that was cancelled
    fiber.future().cancel(true);
    proceed.complete(null);

    assertThatThrownBy(() -> fiber.future().get(5, TimeUnit.SECONDS)).isInstanceOf(CancellationException.class);
    assertThat(outcome.get()).isInstanceOf(Outcome.Errored.class);
  }

  @Test
  void aLongChainOfMapsCanBeCancelledBetweenSteps() throws Exception {
    var count = new AtomicInteger();
    var started = new CompletableFuture<Void>();
    // the transforms run without going back to the main loop, but each one is a cancellation point
    Program<Void, String, Integer> program = Program.success(0);
    for (int i = 0; i < 2_000_000; i++) {
      program = program.map(x -> {
        started.complete(null);
        count.incrementAndGet();
        return x + 1;
      });
    }

    var fiber = program.fork().evalOrElseThrow();
    started.get(5, TimeUnit.SECONDS);
    fiber.<Void, Void>cancel().evalOrElseThrow();

    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(count.get()).isLessThan(2_000_000);
  }

  @Test
  void aFailureThroughALongChainOfFlatMapsCanBeCancelled() throws Exception {
    // the failure goes through the flatMaps without wrapping it again, but each one is still a
    // cancellation point: a finalizer between them sees the cancellation
    var outcome = new AtomicReference<Outcome<String, Integer>>();
    var started = new CompletableFuture<Void>();
    var gate = new CompletableFuture<Void>();
    // the failure is produced in an uncancelable region, so it's already there when the program
    // is cancelled, and it has to go through the flatMaps
    Program<Void, String, Integer> program = Program.<Void, String>task(() -> {
          started.complete(null);
          gate.join();
        })
        .andThen(Program.<Void, String, Integer>failure("boom"))
        .uncancelable();
    for (int i = 0; i < 1_000; i++) {
      program = program.flatMap(x -> Program.success(x + 1));
    }
    program = program.onExit(o -> finalizer(() -> outcome.set(o)));

    var fiber = program.fork().evalOrElseThrow();
    started.get(5, TimeUnit.SECONDS);
    fiber.future().cancel(true);
    gate.complete(null);

    assertThatThrownBy(() -> fiber.future().get(5, TimeUnit.SECONDS)).isInstanceOf(CancellationException.class);
    assertThat(outcome.get()).isEqualTo(Outcome.canceled());
  }

  @Test
  void anExceptionUnwindingWhenTheProgramIsCancelledIsKeptAsSuppressed() throws Exception {
    var finalizing = new CompletableFuture<Void>();
    var release = new CompletableFuture<Void>();
    var error = new IllegalStateException("use");
    // the exception unwinds through a slow finalizer, and the program is cancelled meanwhile
    var program = Program.<Void, String, Unit>raise(() -> error)
        .ensuring(finalizer(() -> {
          finalizing.complete(null);
          release.join();
        }));

    var fiber = program.fork().evalOrElseThrow();
    finalizing.get(5, TimeUnit.SECONDS);
    fiber.future().cancel(true);
    release.complete(null);

    var thrown = fiber.future().handle((_, e) -> e).get(5, TimeUnit.SECONDS);
    // it ends cancelled, but the exception isn't lost
    assertThat(thrown).isInstanceOf(CancellationException.class);
    assertThat(thrown.getSuppressed()).containsExactly(error);
  }

  @Test
  void aFinalizerThatFailsDuringTheCancellationKeepsBothExceptions() throws Exception {
    var finalizing = new CompletableFuture<Void>();
    var release = new CompletableFuture<Void>();
    var error = new IllegalStateException("use");
    var cleanup = new IllegalStateException("cleanup");
    // the exception unwinds through a finalizer that waits and then fails, and the program is
    // cancelled while it waits
    var program = Program.<Void, String, Unit>raise(() -> error)
        .ensuring(finalizer(() -> {
          finalizing.complete(null);
          release.join();
        }).andThen(Program.<Void, Void, Unit>raise(() -> cleanup)));

    var fiber = program.fork().evalOrElseThrow();
    finalizing.get(5, TimeUnit.SECONDS);
    fiber.future().cancel(true);
    release.complete(null);

    var thrown = fiber.future().handle((_, e) -> e).get(5, TimeUnit.SECONDS);
    // it ends cancelled, like when the finalizer succeeds, and nothing is lost
    assertThat(thrown).isInstanceOf(CancellationException.class);
    assertThat(thrown.getSuppressed()).containsExactly(error);
    assertThat(error.getSuppressed()).containsExactly(cleanup);
  }

  @Test
  void anExceptionReachingACatchAllDuringTheCancellationIsKeptAsSuppressed() throws Exception {
    var waiting = new CompletableFuture<Void>();
    var proceed = new CompletableFuture<Void>();
    var error = new IllegalStateException("thrown");
    var handled = new AtomicInteger();
    // the exception is thrown in an uncancelable region while the program is cancelled, and it
    // reaches the catchAll once the region is over
    var program = Program.<Void, String, Unit>uncancelable(_ -> pipe(
            run(() -> {
              waiting.complete(null);
              proceed.join();
            }),
            _ -> Program.<Void, String, Unit>raise(() -> error)))
        .catchAll(_ -> run(handled::incrementAndGet));

    var fiber = program.fork().evalOrElseThrow();
    waiting.get(5, TimeUnit.SECONDS);
    fiber.future().cancel(true);
    proceed.complete(null);

    var thrown = fiber.future().handle((_, e) -> e).get(5, TimeUnit.SECONDS);
    // a cancellation can't be caught, so the handler doesn't run, but the exception isn't lost
    assertThat(thrown).isInstanceOf(CancellationException.class);
    assertThat(thrown.getSuppressed()).containsExactly(error);
    assertThat(handled).hasValue(0);
  }

  @Test
  void anExceptionIsHandledOnceTheCatchAllHandlerHasReceivedIt() throws Exception {
    var handling = new CompletableFuture<Void>();
    var proceed = new CompletableFuture<Void>();
    var error = new IllegalStateException("thrown");
    // the program is cancelled while the handler runs: the exception was already handled, so
    // the cancellation doesn't keep it
    var program = Program.<Void, String, Unit>raise(() -> error)
        .catchAll(_ -> {
          handling.complete(null);
          proceed.join();
          return Program.unit();
        });

    var fiber = program.fork().evalOrElseThrow();
    handling.get(5, TimeUnit.SECONDS);
    fiber.future().cancel(true);
    proceed.complete(null);

    var thrown = fiber.future().handle((_, e) -> e).get(5, TimeUnit.SECONDS);
    assertThat(thrown).isInstanceOf(CancellationException.class);
    assertThat(thrown.getSuppressed()).isEmpty();
  }

  @Test
  void theExceptionOfAFinalizerIsKeptWhenAnOuterFinalizerRunsDuringTheCancellation() throws Exception {
    expected = 1;
    // the inner finalizer throws while the cancellation unwinds, so its exception is added to the
    // cancellation; then the outer finalizer runs, and the cancellation goes on with it
    var program = start().andThen(never())
        .ensuring(Program.<Void, Void, Unit>raise(() -> new IllegalStateException("inner")))
        .ensuring(finalizer(released::incrementAndGet));

    var fiber = program.fork().evalOrElseThrow();
    allStarted.get(5, TimeUnit.SECONDS);
    fiber.future().cancel(true);

    var thrown = fiber.future().handle((_, e) -> e).get(5, TimeUnit.SECONDS);
    assertThat(thrown).isInstanceOf(CancellationException.class);
    assertThat(thrown.getSuppressed()).extracting(Throwable::getMessage).containsExactly("inner");
    assertThat(released).hasValue(1);
  }

  @Test
  void onExitAroundAPolledProgramSeesTheCancellation() {
    // the shape of bracketCase: the release is installed in the region, around the polled use
    var outcome = new AtomicReference<Outcome<String, Unit>>();
    var program = uncancelable(poll ->
        poll.apply(start().andThen(never())).onExit(o -> finalizer(() -> outcome.set(o))));

    var result = parZip(program, failingWhenStarted(1), (_, _) -> "done").eval();

    assertThat(result).isEqualTo(Result.failure("error"));
    assertThat(outcome.get()).isEqualTo(Outcome.canceled());
  }

  @Test
  void pollOutsideARegionDoesNothing() {
    var result = Program.<Void, String, Program.Poll>uncancelable(Program::success)
        .flatMap(poll -> poll.apply(run(executed::incrementAndGet)))
        .eval();

    assertThat(result).isEqualTo(Result.unit());
    assertThat(executed).hasValue(1);
  }

  @Test
  void manyPollsDoNotLeakMaskOrStack() {
    var program = uncancelable(poll -> {
      var body = Program.unit();
      for (int i = 0; i < 100_000; i++) {
        body = body.andThen(poll.apply(Program.unit()));
      }
      return body;
    });

    assertThat(program.eval()).isEqualTo(Result.unit());
  }

  @Test
  void cancellingThePollWaitRunsItsFinalizer() throws Exception {
    expected = 1;
    var program = uncancelable(poll -> poll.apply(
        start().andThen(never()).ensuring(finalizer(released::incrementAndGet))));

    var fiber = program.fork().evalOrElseThrow();
    allStarted.get(5, TimeUnit.SECONDS);
    fiber.<Void, Void>cancel().evalOrElseThrow();

    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(released).hasValue(1);
  }

  @Test
  void nestedPollsInTheRightOrderOpenBothRegions() throws Exception {
    expected = 1;
    var program = uncancelable(outer ->
        uncancelable(inner ->
            closedWait().andThen(
                inner.apply(outer.apply(run(executed::incrementAndGet))))));

    var future = program.fork().evalOrElseThrow().future();
    cancelAndOpen(future);

    assertThatThrownBy(() -> future.get(5, TimeUnit.SECONDS)).isInstanceOf(CancellationException.class);
    assertThat(executed).hasValue(0);
  }

  @Test
  void nestedPollsInTheWrongOrderDoNotOpenTheRegions() throws Exception {
    expected = 1;
    var program = uncancelable(outer ->
        uncancelable(inner ->
            closedWait().andThen(
                outer.apply(inner.apply(run(executed::incrementAndGet))))));

    var future = program.fork().evalOrElseThrow().future();
    cancelAndOpen(future);

    assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo(Result.unit());
    assertThat(executed).hasValue(1);
  }

  @Test
  void anOuterPollInsideAnInnerRegionDoesNothing() throws Exception {
    expected = 1;
    var program = uncancelable(outer ->
        uncancelable(_ ->
            closedWait().andThen(outer.apply(run(executed::incrementAndGet)))));

    var future = program.fork().evalOrElseThrow().future();
    cancelAndOpen(future);

    assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo(Result.unit());
    assertThat(executed).hasValue(1);
  }

  @Test
  void anInnerPollOnlyOpensItsOwnLevel() throws Exception {
    expected = 1;
    var program = uncancelable(_ ->
        uncancelable(inner ->
            closedWait().andThen(inner.apply(run(executed::incrementAndGet)))));

    var future = program.fork().evalOrElseThrow().future();
    cancelAndOpen(future);

    assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo(Result.unit());
    assertThat(executed).hasValue(1);
  }

  @Test
  void applyingThePollTwiceIsTheSameAsOnce() throws Exception {
    expected = 1;
    var program = uncancelable(poll ->
        closedWait().andThen(poll.apply(poll.apply(run(executed::incrementAndGet)))));

    var future = program.fork().evalOrElseThrow().future();
    cancelAndOpen(future);

    assertThatThrownBy(() -> future.get(5, TimeUnit.SECONDS)).isInstanceOf(CancellationException.class);
    assertThat(executed).hasValue(0);
  }

  @Test
  void aSingleRegionPollOpensIt() throws Exception {
    expected = 1;
    var program = uncancelable(poll ->
        closedWait().andThen(poll.apply(run(executed::incrementAndGet))));

    var future = program.fork().evalOrElseThrow().future();
    cancelAndOpen(future);

    assertThatThrownBy(() -> future.get(5, TimeUnit.SECONDS)).isInstanceOf(CancellationException.class);
    assertThat(executed).hasValue(0);
  }

  @Test
  void anEscapedPollDoesNothingAtTheSameDepth() throws Exception {
    expected = 1;
    var escaped = new CompletableFuture<Program.Poll>();
    uncancelable(poll -> {
        escaped.complete(poll);
        return Program.unit();
      }).evalOrElseThrow();

    var program = uncancelable(_ ->
        closedWait().andThen(escaped.join().apply(run(executed::incrementAndGet))));

    var future = program.fork().evalOrElseThrow().future();
    cancelAndOpen(future);

    assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo(Result.unit());
    assertThat(executed).hasValue(1);
  }

  @Test
  void anEscapedPollAtADifferentDepthDoesNothing() throws Exception {
    expected = 1;
    var escaped = new CompletableFuture<Program.Poll>();
    uncancelable(poll -> {
        escaped.complete(poll);
        return Program.unit();
      }).evalOrElseThrow();

    var program = uncancelable(_ ->
        uncancelable(_ ->
            closedWait().andThen(escaped.join().apply(run(executed::incrementAndGet)))));

    var future = program.fork().evalOrElseThrow().future();
    cancelAndOpen(future);

    assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo(Result.unit());
    assertThat(executed).hasValue(1);
  }

  @Test
  void anOuterPollInsideANormalUncancelableDoesNothing() throws Exception {
    expected = 1;
    var program = uncancelable(outer ->
        closedWait()
            .andThen(outer.apply(run(executed::incrementAndGet)))
            .uncancelable());

    var future = program.fork().evalOrElseThrow().future();
    cancelAndOpen(future);

    assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo(Result.unit());
    assertThat(executed).hasValue(1);
  }

  @Test
  void anOuterPollInsideAFinalizerDoesNothing() throws Exception {
    expected = 1;
    var escaped = new CompletableFuture<Program.Poll>();
    var program = uncancelable(poll -> {
      escaped.complete(poll);
      return start().andThen(Program.join(gate));
    }).ensuring(suspend(() ->
        escaped.join().apply(finalizer(executed::incrementAndGet))));

    var future = program.fork().evalOrElseThrow().future();
    cancelAndOpen(future);

    // the deferred cancellation takes effect when the finalizer exits, but the whole finalizer
    // ran: its escaped poll didn't open it
    assertThatThrownBy(() -> future.get(5, TimeUnit.SECONDS)).isInstanceOf(CancellationException.class);
    assertThat(executed).hasValue(1);
  }

  @Test
  void aFinalizerCanCancelItsOwnFiberWithoutWaitingForItself() throws Exception {
    var self = new CompletableFuture<Fiber<Void, Unit>>();
    var finalized = new CompletableFuture<Void>();

    Program<Void, Void, Unit> program = Program.<Void, Void>unit()
        .ensuring(suspend(() -> pipe(
            Program.<Void, Void, Fiber<Void, Unit>>supply(self::join),
            fiber -> fiber.<Void, Void>cancel(),
            _ -> task(() -> finalized.complete(null)))));

    var fiber = program.fork().evalOrElseThrow();
    self.complete(fiber);

    // without the fix, the finalizer waits for its own fiber and this times out
    finalized.get(5, TimeUnit.SECONDS);
    assertThat(fiber.future().handle((_, _) -> null).get(5, TimeUnit.SECONDS)).isNull();
    assertThat(fiber.poll().evalOrElseThrow()).contains(Outcome.canceled());
  }

  /**
   * A program that installs its finalizer, signals that it has started and then waits forever,
   * so it only finishes when it is cancelled.
   */
  private Program<Void, String, Unit> blocked() {
    return start().andThen(never()).ensuring(finalizer(released::incrementAndGet));
  }

  /**
   * A program that fails once the given number of programs have started.
   */
  private Program<Void, String, Unit> failingWhenStarted(int count) {
    return whenStarted(count).andThen(failure("error"));
  }

  private Program<Void, String, Unit> whenStarted(int count) {
    expected = count;
    return Program.join(allStarted);
  }

  /**
   * An executor that runs the first program and rejects the others once it has started, so the
   * rejection always happens with a program already running.
   */
  private Executor rejectingAfterTheFirst() {
    var accepted = new AtomicBoolean();
    return task -> {
      if (accepted.compareAndSet(false, true)) {
        Thread.startVirtualThread(task);
      } else {
        allStarted.join();
        throw new RejectedExecutionException();
      }
    };
  }

  private Program<Void, String, Unit> start() {
    return run(this::signalStarted);
  }

  private void signalStarted() {
    if (started.incrementAndGet() == expected) {
      allStarted.complete(Result.unit());
    }
  }

  // only the sleep tests use delays this long, so they only see their own delays
  private static void awaitLongDelays(int count) {
    var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (DelayScheduler.pendingLongerThan(LONG_DELAY) < count) {
      if (System.nanoTime() > deadline) {
        throw new AssertionError("the delay of the sleep was never scheduled");
      }
      Thread.onSpinWait();
    }
  }

  private Program<Void, String, Unit> closedWait() {
    return start().andThen(Program.join(gate));
  }

  private void cancelAndOpen(CompletableFuture<?> future) throws Exception {
    allStarted.get(5, TimeUnit.SECONDS);
    future.cancel(true);
    gate.complete(Result.unit());
  }

  private static Program<Void, String, Unit> never() {
    return Program.never();
  }

  private static Program<Void, String, Unit> run(Runnable runnable) {
    return task(runnable);
  }

  private static Program<Void, Void, Unit> finalizer(Runnable runnable) {
    return task(runnable);
  }
}
