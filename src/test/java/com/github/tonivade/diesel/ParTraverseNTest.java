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
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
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
    var values = IntStream.range(0, 12).boxed().toList();

    var program = parTraverseN(3, (Integer i) -> pipe(
        task(() -> maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max)),
        _ -> delayed(Delay.ofMillis(30), success(i)),
        result -> pipe(task(running::decrementAndGet), _ -> success(result))), values);

    assertThat(program.eval()).isEqualTo(Result.success(values));
    assertThat(maxRunning).hasValue(3);
  }

  @Test
  void runsAllAtOnceWhenNIsGreaterThanTheNumberOfValues() {
    var running = new AtomicInteger();
    var maxRunning = new AtomicInteger();

    var program = parTraverseN(10, (Integer i) -> pipe(
        task(() -> maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max)),
        _ -> delayed(Delay.ofMillis(100), success(i))), List.of(1, 2, 3));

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

    // the first one fails after a while, and the second one runs forever
    var program = parTraverseN(2, (Integer i) -> pipe(
        task(() -> started.add(i)),
        _ -> switch (i) {
          case 1 -> delayed(Delay.ofMillis(50), failure("error"));
          default -> ensuring(Program.<Void, String, Integer>never(), task(() -> cancelled.add(i)));
        }), List.of(1, 2, 3, 4, 5));

    assertThat(program.eval()).isEqualTo(Result.failure("error"));
    assertThat(started).containsExactlyInAnyOrder(1, 2);
    assertThat(cancelled).containsExactly(2);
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
