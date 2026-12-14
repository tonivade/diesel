/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.catchAll;
import static com.github.tonivade.diesel.Combine.delayed;
import static com.github.tonivade.diesel.Combine.ensuring;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Concurrent.fork;
import static com.github.tonivade.diesel.Concurrent.parAll;
import static com.github.tonivade.diesel.Concurrent.parSequence;
import static com.github.tonivade.diesel.Concurrent.parZip;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.supply;
import static com.github.tonivade.diesel.Program.task;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntSupplier;
import java.util.stream.IntStream;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS)
class CountDownLatchTest {

  @Test
  void ofRejectsNegativeCount() {
    assertThatThrownBy(() -> CountDownLatch.of(-1))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void makeCreatesANewLatchForEachEvaluation() {
    var program = CountDownLatch.make(1);

    var first = program.evalOrElseThrow();
    var second = program.evalOrElseThrow();

    first.countDown().evalOrElseThrow();

    assertThat(first.getCount().evalOrElseThrow()).isZero();
    assertThat(second.getCount().evalOrElseThrow()).isEqualTo(1);
  }

  @Test
  void getCountReturnsTheInitialCount() {
    var latch = CountDownLatch.of(3);

    assertThat(latch.getCount().evalOrElseThrow()).isEqualTo(3);
  }

  @Test
  void countDownDecreasesTheCount() {
    var latch = CountDownLatch.of(2);

    latch.countDown().evalOrElseThrow();

    assertThat(latch.getCount().evalOrElseThrow()).isEqualTo(1);

    latch.countDown().evalOrElseThrow();

    assertThat(latch.getCount().evalOrElseThrow()).isZero();
  }

  @Test
  void countDownDoesNotGoBelowZero() {
    var latch = CountDownLatch.of(1);

    latch.countDown().evalOrElseThrow();
    latch.countDown().evalOrElseThrow();
    latch.countDown().evalOrElseThrow();

    assertThat(latch.getCount().evalOrElseThrow()).isZero();
  }

  @Test
  void awaitReturnsImmediatelyWhenCountIsZero() {
    var latch = CountDownLatch.of(0);

    assertThat(pipe(latch.await(), _ -> success("done")).evalOrElseThrow())
        .isEqualTo("done");
  }

  @Test
  void awaitWaitsUntilCountReachesZero() {
    var latch = CountDownLatch.of(1);
    var countedDown = new AtomicBoolean();

    // the waiter reads the flag when it's released: it's only set right before the count down
    var program = parZip(
        pipe(latch.await(), _ -> supply(countedDown::get)),
        delayed(Delay.ofMillis(50), pipe(task(() -> countedDown.set(true)), _ -> latch.countDown())),
        (released, _) -> released);

    assertThat(program.evalOrElseThrow()).isTrue();
  }

  @Test
  void allWaitersAreReleasedWhenCountReachesZero() {
    var latch = CountDownLatch.of(1);

    var waiters = IntStream.range(0, 100)
        .mapToObj(_ -> latch.await())
        .toList();

    // counts down only once the 100 waiters are waiting, so all of them have to be woken up
    var program = parZip(
        parSequence(waiters),
        pipe(task(() -> awaitWaiting(latch, 100)), _ -> latch.countDown()),
        (results, _) -> results);

    assertThat(program.evalOrElseThrow()).hasSize(100);
  }

  @Test
  void concurrentCountDownsAreNotLost() {
    int count = 1000;
    var latch = CountDownLatch.of(count);

    var decrements = IntStream.range(0, count)
        .mapToObj(_ -> latch.countDown())
        .toList();

    parAll(decrements).evalOrElseThrow();

    assertThat(latch.getCount().evalOrElseThrow()).isZero();
  }

  @Test
  void aCancelledWaiterDoesNotAffectTheLatch() {
    var latch = CountDownLatch.of(1);

    var cancelled = catchAll(latch.await().timeout(Delay.ofMillis(50)), _ -> Program.unit());

    var program = pipe(
        parZip(
            cancelled,
            delayed(Delay.ofMillis(100), pipe(latch.countDown(), _ -> latch.await())),
            (_, _) -> Unit.unit()),
        _ -> latch.getCount());

    assertThat(program.evalOrElseThrow()).isZero();
    assertThat(latch.waiting()).isZero();
  }

  @Test
  void awaitCanBeCalledAfterTheLatchHasReachedZero() {
    var latch = CountDownLatch.of(1);

    var program = pipe(
        latch.countDown(),
        _ -> latch.await(),
        _ -> latch.await());

    assertThat(program.evalOrElseThrow()).isEqualTo(Unit.unit());
  }

  @Test
  void awaitDoesNotCompleteWhileTheCountIsPositive() {
    var latch = CountDownLatch.of(2);

    var program = pipe(latch.countDown(), _ -> latch.await().timeout(Delay.ofMillis(50)));

    assertThatThrownBy(program::evalOrElseThrow).isInstanceOf(TimeoutException.class);
  }

  @RepeatedTest(100)
  void aCancelledCountDownStillWakesUpTheWaiters() {
    var latch = CountDownLatch.of(1);
    var waiter = fork(latch.await()).evalOrElseThrow();
    awaitWaiting(latch, 1);
    var counter = fork(latch.countDown()).evalOrElseThrow();
    counter.cancel().evalOrElseThrow();

    if (latch.getCount().evalOrElseThrow() == 0) {
      assertThat(waiter.join().timeout(Delay.ofSeconds(2)).eval())
          .isEqualTo(Result.success(Unit.unit()));
    } else {
      waiter.cancel().evalOrElseThrow();
    }
  }

  @Test
  void toStringWorksInTheFinalizerOfACancelledProgram() {
    var latch = CountDownLatch.of(1);
    var description = new AtomicReference<String>();
    // a finalizer is a usual place to log, and it runs when the program has already been cancelled
    var program = ensuring(latch.await(), task(() -> description.set(latch.toString())));

    var fiber = fork(program).evalOrElseThrow();
    awaitWaiting(latch, 1);
    fiber.cancel().evalOrElseThrow();

    assertThat(description).hasValue("CountDownLatch[count=1]");
  }

  private static void awaitWaiting(CountDownLatch latch, int expected) {
    await(latch::waiting, expected);
  }

  private static void await(IntSupplier count, int expected) {
    var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (count.getAsInt() < expected) {
      if (System.nanoTime() > deadline) {
        throw new AssertionError("the programs never started waiting");
      }
      Thread.onSpinWait();
    }
  }
}
