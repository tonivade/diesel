/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.test;

import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Program.sleep;
import static com.github.tonivade.diesel.Program.suspend;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tonivade.diesel.Clock;
import com.github.tonivade.diesel.Delay;
import com.github.tonivade.diesel.Program;
import com.github.tonivade.diesel.Result;
import com.github.tonivade.diesel.TestClock;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

/**
 * In another package, so it only uses what is public, like the tests of the applications.
 */
class TestClockUsageTest {

  private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");

  private final TestClock clock = TestClock.create(START);

  @Test
  void retriesEachHour() throws Exception {
    var attempts = new AtomicInteger();
    Program<Void, String, String> request = suspend(
        () -> attempts.incrementAndGet() < 3 ? Program.failure("unavailable") : Program.success("ok"));

    var result = clock.run(request.retry(3, Delay.ofHours(1)).timed()).getOrElseThrow();

    assertThat(result.value()).isEqualTo("ok");
    assertThat(result.duration()).isEqualTo(Duration.ofHours(2));
  }

  @Test
  void checksWhatHappensInBetween() throws Exception {
    var future = clock.evalAsync(sleep(Delay.ofHours(1)));

    clock.advance(Delay.ofMinutes(59));
    assertThat(future).isNotDone();
    assertThat(clock.pendingDelays()).isEqualTo(1);

    clock.advance(Delay.ofMinutes(1));
    assertThat(future).isDone();
    assertThat(clock.pendingDelays()).isZero();
  }

  @Test
  void theServiceOfTheContextHasTheSameTime() throws Exception {
    Program<Clock.Service, Void, Instant> program = pipe(sleep(Delay.ofHours(1)), _ -> Clock.now());

    assertThat(clock.run(program, clock)).isEqualTo(Result.success(START.plus(Duration.ofHours(1))));
    assertThat(clock.currentTime()).isEqualTo(START.plus(Duration.ofHours(1)).toEpochMilli());
  }

  @Test
  void measuresTheSameTimeWithTheServiceOfTheContext() throws Exception {
    var program = Clock.timed(Program.<Clock.Service, Void>sleep(Delay.ofHours(1)));

    assertThat(clock.run(program, clock).getOrElseThrow().duration()).isEqualTo(Duration.ofHours(1));
  }

  @Test
  void cancelsAProgram() throws Exception {
    var future = clock.evalAsync(sleep(Delay.ofHours(1)));
    clock.awaitIdle();

    assertThat(future.cancel(true)).isTrue();

    assertThat(future).isCancelled();
    assertThat(clock.pendingDelays()).isZero();
  }
}
