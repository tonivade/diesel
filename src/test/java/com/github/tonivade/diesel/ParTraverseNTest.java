/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.delayed;
import static com.github.tonivade.diesel.Combine.ensuring;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Concurrent.parTraverseN;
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
import java.util.function.Function;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS)
class ParTraverseNTest {

  @Test
  void returnsTheResultsInTheOrderOfTheValues() {
    // the first values take longer, so they finish last
    var program = parTraverseN(2, (Integer i) -> delayed(Delay.ofMillis(10L * (5 - i)), success(i * 10)), List.of(1, 2, 3, 4, 5));

    assertThat(program.eval()).isEqualTo(Result.success(List.of(10, 20, 30, 40, 50)));
  }

  @Test
  void runsNoMoreThanNProgramsAtTheSameTime() {
    var running = new AtomicInteger();
    var maxRunning = new AtomicInteger();
    // the first n programs wait for each other, so all of them are running at the same time
    var allRunning = new CountDownLatch(3);
    var values = IntStream.range(0, 12).boxed().toList();

    var program = parTraverseN(3, (Integer i) -> pipe(
        task(() -> maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max)),
        _ -> i < 3 ? task(() -> {
          allRunning.countDown();
          await(allRunning);
        }) : Program.unit(),
        _ -> delayed(Delay.ofMillis(30), success(i)),
        result -> pipe(task(running::decrementAndGet), _ -> success(result))), values);

    assertThat(program.eval()).isEqualTo(Result.success(values));
    assertThat(maxRunning).hasValue(3);
  }

  @Test
  void runsAllAtOnceWhenNIsGreaterThanTheNumberOfValues() {
    var running = new AtomicInteger();
    var maxRunning = new AtomicInteger();

    // all of them wait for each other, so they only finish if they are running at the same time
    var allRunning = new CountDownLatch(3);

    var program = parTraverseN(10, (Integer i) -> pipe(
        task(() -> maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max)),
        _ -> task(() -> {
          allRunning.countDown();
          await(allRunning);
        }),
        _ -> success(i)), List.of(1, 2, 3));

    assertThat(program.eval()).isEqualTo(Result.success(List.of(1, 2, 3)));
    assertThat(maxRunning).hasValue(3);
  }

  @Test
  void startsTheProgramsInTheOrderOfTheValues() {
    var order = new ConcurrentLinkedQueue<Integer>();

    var program = parTraverseN(1, (Integer i) -> pipe(task(() -> order.add(i)), _ -> success(i)), List.of(1, 2, 3, 4, 5));

    assertThat(program.eval()).isEqualTo(Result.success(List.of(1, 2, 3, 4, 5)));
    assertThat(order).containsExactly(1, 2, 3, 4, 5);
  }

  @Test
  void failsFastCancelsTheRunningProgramsAndDoesNotStartTheRest() {
    var started = new ConcurrentLinkedQueue<Integer>();
    var cancelled = new ConcurrentLinkedQueue<Integer>();

    // counted down inside ensuring, so the finalizer is installed before the first one fails
    var secondRunning = new CountDownLatch(1);

    // the first one fails once the second one is running forever
    var program = parTraverseN(2, (Integer i) -> pipe(
        task(() -> started.add(i)),
        _ -> switch (i) {
          case 1 -> pipe(task(() -> await(secondRunning)), _ -> failure("error"));
          default -> ensuring(
              pipe(task(secondRunning::countDown), _ -> Program.never()),
              task(() -> cancelled.add(i)));
        }), List.of(1, 2, 3, 4, 5));

    assertThat(program.eval()).isEqualTo(Result.failure("error"));
    assertThat(started).containsExactlyInAnyOrder(1, 2);
    assertThat(cancelled).containsExactly(2);
  }

  @Test
  void anExceptionThrownByTheFunctionCancelsTheRunningProgramsAndDoesNotStartTheRest() {
    var started = new ConcurrentLinkedQueue<Integer>();
    var cancelled = new ConcurrentLinkedQueue<Integer>();
    var secondStarted = new CountDownLatch(1);

    // the function throws for the first value once the second one is running forever
    var program = parTraverseN(2, (Integer i) -> {
      if (i == 1) {
        await(secondStarted);
        throw new IllegalStateException("boom");
      }
      return pipe(
          task(() -> started.add(i)),
          _ -> ensuring(
              pipe(
                  task(secondStarted::countDown),
                  _ -> Program.<Void, String, Integer>never()
              ),
              task(() -> cancelled.add(i))
          )
      );
    }, List.of(1, 2, 3, 4, 5));

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("boom");
    assertThat(started).containsExactly(2);
    assertThat(cancelled).containsExactly(2);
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

  @Test
  void handlesManyValuesWithoutOverflowingTheStack() {
    var values = IntStream.range(0, 100_000).boxed().toList();

    var program = parTraverseN(2, (Integer i) -> success(i), values);

    assertThat(program.eval()).isEqualTo(Result.success(values));
  }

  @Test
  void canBeEvaluatedMoreThanOnce() {
    var program = parTraverseN(1, (Integer i) -> success(i), List.of(1, 2, 3));

    assertThat(program.eval()).isEqualTo(Result.success(List.of(1, 2, 3)));
    assertThat(program.eval()).isEqualTo(Result.success(List.of(1, 2, 3)));
  }

  @Test
  void anEmptyCollectionReturnsAnEmptyCollection() {
    var program = parTraverseN(2, (Integer i) -> success(i), List.of());

    assertThat(program.eval()).isEqualTo(Result.success(List.of()));
  }

  @Test
  void rejectsANonPositiveN() {
    assertThatThrownBy(() -> parTraverseN(0, (Integer i) -> success(i), List.of(1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> parTraverseN(-1, (Integer i) -> success(i), List.of(1)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @SuppressWarnings("NullAway")
  void rejectsNullArgumentsWhenTheProgramIsCreated() {
    Function<Integer, Program<Void, Void, Integer>> function = Program::success;
    // with an empty collection too, where the executor and the function are never used
    assertThatThrownBy(() -> parTraverseN(null, 2, function, List.of()))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> parTraverseN(2, null, List.<Integer>of()))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> parTraverseN(2, function, null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void usesTheGivenExecutorWithNoMoreThanNThreads() {
    var executed = new AtomicInteger();
    try (var executor = Executors.newFixedThreadPool(2)) {
      Executor counting = command -> {
        executed.incrementAndGet();
        executor.execute(command);
      };

      var program = parTraverseN(counting, 2, (Integer i) -> success(i * 2), List.of(1, 2, 3, 4));

      assertThat(program.eval()).isEqualTo(Result.success(List.of(2, 4, 6, 8)));
      // one task for each of the n programs that run the values
      assertThat(executed).hasValue(2);
    }
  }
}
