/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.delayed;
import static com.github.tonivade.diesel.Combine.ensuring;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Concurrent.parSequenceN;
import static com.github.tonivade.diesel.Concurrent.parTraverse;
import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.task;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS)
class ParTraverseTest {

  @Nested
  class ParTraverse {

    @Test
    void returnsTheResultsInTheOrderOfTheValues() {
      // the first values take longer, so they finish last
      var program = parTraverse((Integer i) -> delayed(Delay.ofMillis(10L * (5 - i)), success(i * 10)), List.of(1, 2, 3, 4, 5));

      assertThat(program.eval()).isEqualTo(Result.success(List.of(10, 20, 30, 40, 50)));
    }

    @Test
    void runsAllTheProgramsAtTheSameTime() {
      // all of them wait for each other, so they only finish if they are running at the same time
      var allRunning = new CountDownLatch(5);

      var program = parTraverse((Integer i) -> pipe(
          task(() -> {
            allRunning.countDown();
            await(allRunning);
          }),
          _ -> success(i)), List.of(1, 2, 3, 4, 5));

      assertThat(program.eval()).isEqualTo(Result.success(List.of(1, 2, 3, 4, 5)));
    }

    @Test
    void callsTheFunctionOnlyWhenTheProgramRuns() {
      var calls = new AtomicInteger();

      var program = parTraverse((Integer i) -> {
        calls.incrementAndGet();
        return success(i);
      }, List.of(1, 2, 3));

      assertThat(calls).hasValue(0);
      assertThat(program.eval()).isEqualTo(Result.success(List.of(1, 2, 3)));
      assertThat(calls).hasValue(3);
    }

    @Test
    void failsFastAndCancelsTheRunningPrograms() {
      var cancelled = new ConcurrentLinkedQueue<Integer>();
      // counted down inside ensuring, so the finalizers are installed before the first one fails
      var othersRunning = new CountDownLatch(2);

      // the first one fails once the others are running forever
      var program = parTraverse((Integer i) -> switch (i) {
        case 1 -> pipe(task(() -> await(othersRunning)), _ -> failure("error"));
        default -> ensuring(
            pipe(task(othersRunning::countDown), _ -> Program.never()),
            task(() -> cancelled.add(i)));
      }, List.of(1, 2, 3));

      assertThat(program.eval()).isEqualTo(Result.failure("error"));
      assertThat(cancelled).containsExactlyInAnyOrder(2, 3);
    }

    @Test
    void anEmptyCollectionReturnsAnEmptyCollection() {
      var program = parTraverse((Integer i) -> success(i), List.of());

      assertThat(program.eval()).isEqualTo(Result.success(List.of()));
    }
  }

  @Nested
  class ParSequenceN {

    @Test
    void returnsTheResultsInTheOrderOfThePrograms() {
      // the first programs take longer, so they finish last
      List<Program<Void, Void, Integer>> programs = IntStream.rangeClosed(1, 5)
          .<Program<Void, Void, Integer>>mapToObj(i -> delayed(Delay.ofMillis(10L * (5 - i)), success(i)))
          .toList();

      assertThat(parSequenceN(2, programs).eval()).isEqualTo(Result.success(List.of(1, 2, 3, 4, 5)));
    }

    @Test
    void runsNoMoreThanNProgramsAtTheSameTime() {
      var running = new AtomicInteger();
      var maxRunning = new AtomicInteger();
      // the first n programs wait for each other, so all of them are running at the same time
      var allRunning = new CountDownLatch(3);
      List<Program<Void, Void, Integer>> programs = IntStream.range(0, 12)
          .<Program<Void, Void, Integer>>mapToObj(i -> pipe(
              task(() -> maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max)),
              _ -> i < 3 ? task(() -> {
                allRunning.countDown();
                await(allRunning);
              }) : Program.unit(),
              _ -> delayed(Delay.ofMillis(30), success(i)),
              result -> pipe(task(running::decrementAndGet), _ -> success(result))))
          .toList();

      assertThat(parSequenceN(3, programs).eval())
          .isEqualTo(Result.success(IntStream.range(0, 12).boxed().toList()));
      assertThat(maxRunning).hasValue(3);
    }

    @Test
    void usesTheGivenExecutorWithNoMoreThanNThreads() {
      var executed = new AtomicInteger();
      try (var executor = Executors.newFixedThreadPool(2)) {
        Executor counting = command -> {
          executed.incrementAndGet();
          executor.execute(command);
        };
        List<Program<Void, Void, Integer>> programs = List.of(success(1), success(2), success(3), success(4));

        assertThat(parSequenceN(counting, 2, programs).eval()).isEqualTo(Result.success(List.of(1, 2, 3, 4)));
        // one task for each of the n programs that run the others
        assertThat(executed).hasValue(2);
      }
    }

    @Test
    void anEmptyCollectionReturnsAnEmptyCollection() {
      assertThat(parSequenceN(2, List.<Program<Void, Void, Integer>>of()).eval())
          .isEqualTo(Result.success(List.of()));
    }

    @Test
    void rejectsANonPositiveN() {
      List<Program<Void, Void, Integer>> programs = List.of(success(1));

      assertThatThrownBy(() -> parSequenceN(0, programs)).isInstanceOf(IllegalArgumentException.class);
    }
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(5, TimeUnit.SECONDS)) {
        throw new AssertionError("timed out waiting for the latch");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AssertionError(e);
    }
  }
}
