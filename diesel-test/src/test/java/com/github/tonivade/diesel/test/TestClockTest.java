/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.test;

import static com.github.tonivade.diesel.Combine.delayed;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Concurrent.fork;
import static com.github.tonivade.diesel.Concurrent.forkDaemon;
import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.never;
import static com.github.tonivade.diesel.Program.sleep;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.suspend;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tonivade.diesel.Combine;
import com.github.tonivade.diesel.Concurrent;
import com.github.tonivade.diesel.Deferred;
import com.github.tonivade.diesel.Delay;
import com.github.tonivade.diesel.Either;
import com.github.tonivade.diesel.Program;
import com.github.tonivade.diesel.Queue;
import com.github.tonivade.diesel.Result;
import com.github.tonivade.diesel.Schedule;
import com.github.tonivade.diesel.Supervisor;
import com.github.tonivade.diesel.Unit;
import com.github.tonivade.diesel.internal.Scheduler;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS)
class TestClockTest {

  private static final Delay HOUR = Delay.ofHours(1);

  private final TestClock clock = TestClock.create();

  @Test
  void aDelayExpiresOnlyWhenTheClockReachesIt() throws Exception {
    var result = clock.evalAsync(Program.<Void, Void>sleep(HOUR).timed());

    clock.advance(Delay.ofMinutes(59));
    assertThat(result).isNotDone();

    clock.advance(Delay.ofMinutes(1));
    assertThat(result.get().getOrElseThrow().duration()).isEqualTo(Duration.ofHours(1));
  }

  @Test
  void aForkUsesTheClockOfItsParent() throws Exception {
    assertUsesTheClock(pipe(fork(delayed(HOUR, () -> 1)), fiber -> fiber.join()));
  }

  @Test
  void aForkInAnotherThreadUsesTheClockOfItsParent() throws Exception {
    // the thread of the executor already exists, so it can't inherit anything
    var executor = Executors.newSingleThreadExecutor();
    try {
      executor.submit(() -> {}).get();

      assertUsesTheClock(pipe(fork(delayed(HOUR, () -> 1), executor), fiber -> fiber.join()));
    } finally {
      executor.shutdownNow(); // close would wait for the delay if the test fails
    }
  }

  @Test
  void aDaemonForkUsesTheClockOfTheProgramThatStartsIt() throws Exception {
    assertUsesTheClock(pipe(forkDaemon(delayed(HOUR, () -> 1)), fiber -> fiber.join()));
  }

  @Test
  void aSupervisedProgramUsesTheClockOfTheProgramThatStartsIt() throws Exception {
    assertUsesTheClock(Supervisor.<Void, Void>make().use(
        supervisor -> pipe(supervisor.supervise(delayed(HOUR, () -> 1)), fiber -> fiber.join())));
  }

  @Test
  void anAsyncEvaluationUsesTheClockOfTheThreadThatStartsIt() throws Exception {
    Program<Void, Void, Integer> program = delayed(HOUR, () -> 1);

    var result = ScopedValue.where(Scheduler.CURRENT, clock.scheduler()).call(() -> program.evalAsync());

    clock.advance(HOUR);

    assertThat(result.get()).isEqualTo(Result.success(1));
  }

  @Test
  void aFinalizerUsesTheClock() throws Exception {
    assertUsesTheClock(Program.<Void, Void, Integer>success(1).ensuring(sleep(HOUR)));
  }

  @Test
  void aCancelledDelayIsRemoved() throws Exception {
    var result = clock.evalAsync(Concurrent.<Void, Void, Unit, Unit>race(sleep(HOUR), sleep(Delay.ofMinutes(1))));

    clock.advance(Delay.ofMinutes(1));

    assertThat(result.get().getOrElseThrow()).isEqualTo(Either.right(Unit.unit()));
    assertThat(clock.pendingDelays()).isZero();
  }

  @Test
  void retriesATimeoutAfterADelay() throws Exception {
    var attempts = new AtomicInteger();
    // counted outside the timeout: it can cancel the request before it starts
    Program<Void, String, Integer> request = suspend(() -> {
      Program<Void, String, Integer> attempt = attempts.incrementAndGet() < 3 ? never() : success(10);
      return attempt.timeoutFail(Delay.ofMinutes(1), () -> "timeout");
    });

    var result = clock.evalAsync(request.retry(3, HOUR).timed());

    for (int i = 0; i < 2; i++) {
      clock.advance(Delay.ofMinutes(1)); // the request times out
      clock.advance(HOUR);               // the delay before the next attempt
    }

    var value = result.get().getOrElseThrow();
    assertThat(value.value()).isEqualTo(10);
    assertThat(value.duration()).isEqualTo(Duration.ofMinutes(122));
    assertThat(attempts).hasValue(3);
  }

  @Test
  void twoClocksAreIndependent() throws Exception {
    var other = TestClock.create();
    var result = clock.evalAsync(Program.<Void, Void>sleep(HOUR));
    var otherResult = other.evalAsync(Program.<Void, String>sleep(HOUR).andThen(failure("error")));

    other.advance(HOUR);

    assertThat(otherResult.get()).isEqualTo(Result.failure("error"));
    assertThat(result).isNotDone();
    clock.advance(HOUR);
    assertThat(result.get()).isEqualTo(Result.unit());
  }

  @Test
  void twoEvaluationsWithDifferentClocksCanShareAnExecutor() throws Exception {
    var other = TestClock.create();
    var executor = Executors.newSingleThreadExecutor();
    try {
      Program<Void, Void, Integer> program = delayed(HOUR, () -> 1);

      var result = ScopedValue.where(Scheduler.CURRENT, clock.scheduler()).call(() -> program.evalAsync(null, executor));
      var otherResult = ScopedValue.where(Scheduler.CURRENT, other.scheduler()).call(() -> program.evalAsync(null, executor));

      // the second one runs in the same thread, once the first one has finished
      clock.advance(HOUR);
      assertThat(result.get()).isEqualTo(Result.success(1));

      other.advance(HOUR);
      assertThat(otherResult.get()).isEqualTo(Result.success(1));
    } finally {
      executor.shutdownNow(); // close would wait for the delay if the test fails
    }
  }

  @Test
  void theClockStopsAtEachDelay() throws Exception {
    var result = clock.evalAsync(Program.<Void, Void>sleep(HOUR).andThen(sleep(HOUR)).timed());

    clock.advance(Delay.ofHours(2));

    // the second delay started when the first one expired, and not at 2 hours
    assertThat(result.get().getOrElseThrow().duration()).isEqualTo(Duration.ofHours(2));
  }

  @Test
  void timersThatExpireAtTheSameTimeRunInTheOrderTheyWereCreated() throws Exception {
    var calls = new ArrayList<Integer>();
    clock.scheduler().schedule(Delay.ofHours(2), () -> calls.add(4));
    for (int i = 1; i <= 3; i++) {
      var call = i;
      clock.scheduler().schedule(HOUR, () -> calls.add(call));
    }

    clock.advance(Delay.ofHours(2));

    assertThat(calls).containsExactly(1, 2, 3, 4);
  }

  @Test
  void runFailsWhenNothingCanWakeUpTheProgram() {
    assertThatThrownBy(() -> clock.run(Program.<Void, Void, Unit>never()))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("can't wake up");
  }

  @Test
  void runDoesNotCancelTheProgramWhenItFails() throws Exception {
    var external = new CompletableFuture<Result<Void, Integer>>();
    var released = new CountDownLatch(1);
    Program<Void, Void, Integer> program = Program.<Void, Void, Integer>join(external)
        .ensuring(Program.task(released::countDown));

    assertThatThrownBy(() -> clock.run(program)).isInstanceOf(AssertionError.class);
    clock.awaitIdle();
    assertThat(released.getCount()).isEqualTo(1);

    // it was still waiting, so it goes on
    external.complete(Result.success(1));
    assertThat(released.await(5, TimeUnit.SECONDS)).isTrue();
  }

  @Test
  void aProgramThatWaitsForAnExternalFutureCanBeCancelled() throws Exception {
    var released = new AtomicInteger();
    Program<Void, Void, Integer> program = Program.<Void, Void, Integer>join(new CompletableFuture<>())
        .ensuring(Program.task(released::incrementAndGet));

    var future = clock.evalAsync(program);
    clock.awaitIdle();

    assertThat(future.cancel(true)).isTrue();
    assertThat(released).hasValue(1);
  }

  @Test
  void theForksOfAProgramThatEndsGoOnAfterRun() throws Exception {
    var calls = new AtomicInteger();
    Program<Void, Void, Integer> background = delayed(HOUR, calls::incrementAndGet);

    clock.run(fork(background));
    assertThat(calls).hasValue(0);

    clock.advance(HOUR);
    assertThat(calls).hasValue(1);
  }

  @Test
  void runThrowsTheOriginalException() {
    var error = new IllegalStateException("boom");

    assertThatThrownBy(() -> clock.run(Program.<Void, Void, Unit>raise(() -> error))).isSameAs(error);
  }

  @Test
  void programsWakeUpInTheOrderOfTheirDelays() throws Exception {
    var expected = IntStream.rangeClosed(1, 200).boxed().toList();
    var minutes = new ArrayList<>(expected);
    Collections.shuffle(minutes);
    var calls = new ConcurrentLinkedQueue<Integer>();
    var programs = minutes.stream()
        .map(minute -> Combine.<Void, Void, Boolean>delayed(Delay.ofMinutes(minute), () -> calls.add(minute)))
        .toList();

    var result = clock.run(Concurrent.parAll(programs).timed());

    assertThat(calls).containsExactlyElementsOf(expected);
    assertThat(result.getOrElseThrow().duration()).isEqualTo(Duration.ofMinutes(200));
  }

  @Test
  void retryWaitsTheDelaysOfAnExponentialSchedule() throws Exception {
    Program<Void, String, Integer> program = failure("error");
    var schedule = Schedule.<Void, String>exponential(Delay.ofMillis(100), 2).and(Schedule.recurs(3));

    var result = clock.run(program.retry(schedule).timedResult()).getOrElseThrow();

    assertThat(result.value()).isEqualTo(Result.failure("error"));
    assertThat(result.duration()).isEqualTo(Duration.ofMillis(100 + 200 + 400));
  }

  @Test
  void repeatWaitsTheDelayBeforeEachRepetition() throws Exception {
    var calls = new AtomicInteger();
    Program<Void, Void, Integer> program = Program.supply(calls::incrementAndGet);

    var result = clock.run(program.repeat(3, HOUR).timed()).getOrElseThrow();

    assertThat(result.value()).isEqualTo(4);
    assertThat(result.duration()).isEqualTo(Duration.ofHours(3));
  }

  @Test
  void waitsForAProgramThatIsWorking() throws Exception {
    var result = clock.evalAsync(Program.<Void, Void>interruptibleTask(
        Runnable::run, () -> Thread.sleep(200)) // real time
        .andThen(sleep(HOUR)).timed());

    clock.advance(HOUR);

    assertThat(result.get().getOrElseThrow().duration()).isEqualTo(Duration.ofHours(1));
  }

  @Test
  void waitsForAnInterruptibleTaskInAnotherThread() throws Exception {
    var program = Concurrent.<Void, Void, Unit, Unit>race(
        Program.interruptibleTask(() -> Thread.sleep(200)), sleep(HOUR));

    assertThat(clock.run(program).getOrElseThrow()).isEqualTo(Either.left(Unit.unit()));
  }

  @Test
  void aProgramQueuedBehindOneThatWaitsDoesNotStopTheClock() throws Exception {
    var executor = Executors.newFixedThreadPool(2);
    try {
      Program<Void, Void, Integer> program = delayed(HOUR, () -> 1);

      var result = clock.run(Concurrent.parSequence(executor, program, program, program, program, program).timed());

      assertThat(result.getOrElseThrow().duration()).isEqualTo(Duration.ofHours(3));
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void anExecutorThatSharesItsThreadsWithAnother() throws Exception {
    var executor = Executors.newSingleThreadExecutor();
    Executor wrapper = task -> executor.execute(task);
    try {
      Program<Void, Void, Integer> program = delayed(HOUR, () -> 1);

      // the second one is queued behind the first one, although their executors are different
      var result = clock.run(pipe(
          fork(program, wrapper),
          first -> pipe(
              fork(program, executor),
              second -> Combine.zip(first.join(), second.join(), Integer::sum))).timed());

      assertThat(result.getOrElseThrow().value()).isEqualTo(2);
      assertThat(result.getOrElseThrow().duration()).isEqualTo(Duration.ofHours(2));
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void anExecutorThatRunsTheProgramInTheSameThread() throws Exception {
    var program = pipe(fork(delayed(HOUR, () -> 1), Runnable::run), fiber -> fiber.join());

    assertThat(clock.run(program)).isEqualTo(Result.success(1));
  }

  @Test
  void aQueueBetweenTwoPrograms() throws Exception {
    var queue = Queue.<Integer>bounded(1);
    Program<Void, Void, Unit> producer = pipe(
        sleep(HOUR), _ -> queue.offer(1), _ -> sleep(HOUR), _ -> queue.offer(2));
    Program<Void, Void, Integer> consumer = pipe(
        queue.<Void, Void>take(), a -> Combine.chain(queue.<Void, Void>take(), b -> a + b));
    var program = Concurrent.parZip(producer, consumer, (_, sum) -> sum);

    var result = clock.run(program.timed()).getOrElseThrow();

    assertThat(result.value()).isEqualTo(3);
    assertThat(result.duration()).isEqualTo(Duration.ofHours(2));
  }

  @Test
  void waitsForTheFinalizersOfTheForksOfAProgramThatEnds() throws Exception {
    // the parent cancels its fork when it ends, and waits for its finalizer
    var started = Deferred.<Unit>create();
    Program<Void, Void, Unit> child = started.<Void, Void>complete(Unit.unit())
        .andThen(Program.<Void, Void, Unit>never()).ensuring(sleep(HOUR));
    Program<Void, Void, Unit> parent = pipe(fork(child), _ -> started.get());

    var result = clock.run(pipe(fork(parent), fiber -> fiber.<Void>join()).timed());

    assertThat(result.getOrElseThrow().duration()).isEqualTo(Duration.ofHours(1));
  }

  @Test
  void itsExecutorRunsALimitedNumberOfPrograms() throws Exception {
    Program<Void, Void, Integer> program = delayed(HOUR, () -> 1);

    var programs = Collections.nCopies(50, program);
    var result = clock.run(Concurrent.parSequence(clock.executor(5), programs).timed());

    assertThat(result.getOrElseThrow().duration()).isEqualTo(Duration.ofHours(10));
  }

  @Test
  void itsExecutorCanBeWrapped() throws Exception {
    Program<Void, Void, Integer> program = delayed(HOUR, () -> 1);
    var executor = clock.executor(1);
    Executor wrapper = task -> executor.execute(task);

    var result = clock.run(Concurrent.parZip(program, program, Integer::sum, wrapper).timed());

    assertThat(result.getOrElseThrow().duration()).isEqualTo(Duration.ofHours(2));
  }

  @Test
  void runDoesNotWaitForTheDaemonsOfAProgramThatEnds() throws Exception {
    var stop = new CountDownLatch(1);
    try {
      Program<Void, Void, Unit> working = Program.interruptibleTask(Runnable::run, () -> stop.await());

      var result = clock.run(pipe(forkDaemon(working), _ -> success(1)));

      assertThat(result).isEqualTo(Result.success(1));
    } finally {
      stop.countDown();
    }
  }

  @Test
  void aFiberWithAFinalizerThatSleepsCanBeCancelled() throws Exception {
    Program<Void, Void, Unit> program = Program.<Void, Void, Unit>never().ensuring(sleep(HOUR));

    var result = clock.run(pipe(
        fork(program),
        fiber -> pipe(sleep(HOUR), _ -> fiber.<Void, Void>cancel())).timed());

    assertThat(result.getOrElseThrow().duration()).isEqualTo(Duration.ofHours(2));
  }

  @Test
  void itsExecutorNeedsAtLeastOneThread() {
    assertThatThrownBy(() -> clock.executor(0)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void anExecutorOfAnotherClock() throws Exception {
    var program = pipe(fork(delayed(HOUR, () -> 1), TestClock.create().executor(1)), fiber -> fiber.join());

    assertThat(clock.run(program)).isEqualTo(Result.success(1));
  }

  @Test
  void cancellingASleepRemovesItsDelay() throws Exception {
    var result = clock.evalAsync(sleep(HOUR));

    clock.awaitIdle();

    assertThat(clock.pendingDelays()).isEqualTo(1);

    assertThat(result.cancel(true)).isTrue();

    assertThat(clock.pendingDelays()).isZero();
  }

  @Test
  void timeoutRemovesItsDelayWhenTheProgramFinishesFirst() throws Exception {
    var result = clock.run(success("done").timeout(HOUR));

    assertThat(result).isEqualTo(Result.success("done"));
    assertThat(clock.pendingDelays()).isZero();
  }

  private void assertUsesTheClock(Program<Void, Void, Integer> program) throws Exception {
    var result = clock.evalAsync(program);

    clock.advance(HOUR);

    assertThat(result.get()).isEqualTo(Result.success(1));
  }
}
