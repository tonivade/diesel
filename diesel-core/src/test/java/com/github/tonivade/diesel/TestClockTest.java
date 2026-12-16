/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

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

import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS)
class TestClockTest {

  private static final Delay HOUR = Delay.ofHours(1);

  private final TestClock clock = new TestClock();

  @Test
  void aDelayExpiresOnlyWhenTheClockReachesIt() throws Exception {
    var result = clock.eval(Program.<Void, Void>sleep(HOUR).timed());

    clock.awaitTimers(1);
    clock.advance(Delay.ofMinutes(59));
    clock.awaitTimers(1);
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

    var result = ScopedValue.where(Scheduler.CURRENT, clock).call(() -> program.evalAsync());

    clock.awaitTimers(1);
    clock.advance(HOUR);

    assertThat(result.get()).isEqualTo(Result.success(1));
  }

  @Test
  void aFinalizerUsesTheClock() throws Exception {
    assertUsesTheClock(Program.<Void, Void, Integer>success(1).ensuring(sleep(HOUR)));
  }

  @Test
  void aCancelledDelayIsRemoved() throws Exception {
    var result = clock.eval(Concurrent.<Void, Void, Unit, Unit>race(sleep(HOUR), sleep(Delay.ofMinutes(1))));

    clock.awaitTimers(2);
    clock.advance(Delay.ofMinutes(1));

    assertThat(result.get().getOrElseThrow()).isEqualTo(Either.right(Unit.unit()));
    clock.awaitTimers(0);
  }

  @Test
  void retriesATimeoutAfterADelay() throws Exception {
    var attempts = new AtomicInteger();
    // counted outside the timeout: it can cancel the request before it starts
    Program<Void, String, Integer> request = suspend(() -> {
      Program<Void, String, Integer> attempt = attempts.incrementAndGet() < 3 ? never() : success(10);
      return attempt.timeoutFail(Delay.ofMinutes(1), () -> "timeout");
    });

    var result = clock.eval(request.retry(3, HOUR).timed());

    for (int i = 0; i < 2; i++) {
      clock.awaitTimers(1);
      clock.advance(Delay.ofMinutes(1)); // the request times out
      clock.awaitTimers(1);
      clock.advance(HOUR);               // the delay before the next attempt
    }

    var value = result.get().getOrElseThrow();
    assertThat(value.value()).isEqualTo(10);
    assertThat(value.duration()).isEqualTo(Duration.ofMinutes(122));
    assertThat(attempts).hasValue(3);
  }

  @Test
  void twoClocksAreIndependent() throws Exception {
    var other = new TestClock();
    var result = clock.eval(Program.<Void, Void>sleep(HOUR));
    var otherResult = other.eval(Program.<Void, String>sleep(HOUR).andThen(failure("error")));

    clock.awaitTimers(1);
    other.awaitTimers(1);
    other.advance(HOUR);

    assertThat(otherResult.get()).isEqualTo(Result.failure("error"));
    assertThat(result).isNotDone();
    clock.advance(HOUR);
    assertThat(result.get()).isEqualTo(Result.unit());
  }

  @Test
  void twoEvaluationsWithDifferentClocksCanShareAnExecutor() throws Exception {
    var other = new TestClock();
    var executor = Executors.newSingleThreadExecutor();
    try {
      Program<Void, Void, Integer> program = delayed(HOUR, () -> 1);

      var result = ScopedValue.where(Scheduler.CURRENT, clock).call(() -> program.evalAsync(null, executor));
      var otherResult = ScopedValue.where(Scheduler.CURRENT, other).call(() -> program.evalAsync(null, executor));

      // the second one runs in the same thread, once the first one has finished
      clock.awaitTimers(1);
      clock.advance(HOUR);
      assertThat(result.get()).isEqualTo(Result.success(1));

      other.awaitTimers(1);
      clock.awaitTimers(0);
      other.advance(HOUR);
      assertThat(otherResult.get()).isEqualTo(Result.success(1));
    } finally {
      executor.shutdownNow(); // close would wait for the delay if the test fails
    }
  }

  @Test
  void aDelayStartedWhileTheClockAdvancesCountsFromTheNewTime() throws Exception {
    var result = clock.eval(Program.<Void, Void>sleep(HOUR).andThen(sleep(HOUR)).timed());

    clock.awaitTimers(1);
    clock.advance(Delay.ofHours(2));
    // the clock was already at 2 hours when the second delay started, so it expires at 3
    clock.awaitTimers(1);
    assertThat(result).isNotDone();

    clock.advance(HOUR);
    assertThat(result.get().getOrElseThrow().duration()).isEqualTo(Duration.ofHours(3));
  }

  @Test
  void timersThatExpireAtTheSameTimeRunInTheOrderTheyWereCreated() {
    var calls = new ArrayList<Integer>();
    clock.schedule(Delay.ofHours(2), () -> calls.add(4));
    for (int i = 1; i <= 3; i++) {
      var call = i;
      clock.schedule(HOUR, () -> calls.add(call));
    }

    clock.advance(Delay.ofHours(2));

    assertThat(calls).containsExactly(1, 2, 3, 4);
  }

  private void assertUsesTheClock(Program<Void, Void, Integer> program) throws Exception {
    var result = clock.eval(program);

    clock.awaitTimers(1);
    clock.advance(HOUR);

    assertThat(result.get()).isEqualTo(Result.success(1));
  }
}
