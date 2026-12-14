/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.ensuring;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Concurrent.fork;
import static com.github.tonivade.diesel.Concurrent.parSequence;
import static com.github.tonivade.diesel.Program.task;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntSupplier;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS)
class CyclicBarrierTest {

  @Test
  void ofRejectsNonPositiveParties() {
    assertThatThrownBy(() -> CyclicBarrier.of(0))
        .isInstanceOf(IllegalArgumentException.class);

    assertThatThrownBy(() -> CyclicBarrier.of(-1))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void makeCreatesANewBarrierForEachEvaluation() {
    var program = CyclicBarrier.make(2);

    var first = program.evalOrElseThrow();
    var second = program.evalOrElseThrow();

    assertThat(first).isNotSameAs(second);
    assertThat(first.getParties()).isEqualTo(2);
    assertThat(second.getWaiting().evalOrElseThrow()).isZero();
  }

  @Test
  void getPartiesReturnsTheConfiguredNumber() {
    var barrier = CyclicBarrier.of(3);

    assertThat(barrier.getParties()).isEqualTo(3);
  }

  @Test
  void awaitReleasesAllParticipantsWhenTheLastOneArrives() {
    var barrier = CyclicBarrier.of(3);

    var result = parSequence(List.of(
        barrier.await(),
        barrier.await(),
        barrier.await()
    )).evalOrElseThrow();

    assertThat(result).hasSize(3);
    assertThat(barrier.getWaiting().evalOrElseThrow()).isZero();
  }

  @Test
  void barrierCanBeReusedAcrossGenerations() {
    var barrier = CyclicBarrier.of(3);

    runGeneration(barrier);
    runGeneration(barrier);
    runGeneration(barrier);

    assertThat(barrier.getWaiting().evalOrElseThrow()).isZero();
  }

  @Test
  void aBarrierOfOneParticipantNeverWaits() {
    var barrier = CyclicBarrier.of(1);

    var program = pipe(barrier.await(), _ -> barrier.await(), _ -> barrier.await());

    assertThat(program.evalOrElseThrow()).isEqualTo(Unit.unit());
    assertThat(barrier.getWaiting().evalOrElseThrow()).isZero();
  }

  @Test
  void cancellingAWaitingParticipantBreaksTheBarrier() {
    var barrier = CyclicBarrier.of(4);

    var first = fork(barrier.await()).evalOrElseThrow();
    var second = fork(barrier.await()).evalOrElseThrow();
    var third = fork(barrier.await()).evalOrElseThrow();

    awaitWaiting(barrier, 3);

    first.cancel().evalOrElseThrow();

    assertThat(first.poll().evalOrElseThrow()).isEqualTo(Optional.of(Outcome.canceled()));
    // all the other participants are woken up, each one with its own exception
    var secondError = catchThrowable(() -> second.join().timeout(Delay.ofSeconds(2)).evalOrElseThrow());
    var thirdError = catchThrowable(() -> third.join().timeout(Delay.ofSeconds(2)).evalOrElseThrow());
    assertThat(secondError).isInstanceOf(CyclicBarrier.BrokenBarrierException.class);
    assertThat(thirdError).isInstanceOf(CyclicBarrier.BrokenBarrierException.class);
    assertThat(secondError).isNotSameAs(thirdError);

    assertThat(barrier.isBroken().evalOrElseThrow()).isTrue();
    assertThat(barrier.getWaiting().evalOrElseThrow()).isZero();
  }

  @Test
  void aTimeoutWhileWaitingBreaksTheBarrier() {
    var barrier = CyclicBarrier.of(3);

    var second = fork(barrier.await()).evalOrElseThrow();
    awaitWaiting(barrier, 1);

    // the first one gives up waiting, and the barrier is broken for the second one
    assertThatThrownBy(() -> barrier.await().timeout(Delay.ofMillis(50)).evalOrElseThrow())
        .isInstanceOf(TimeoutException.class);
    assertThatThrownBy(() -> second.join().timeout(Delay.ofSeconds(2)).evalOrElseThrow())
        .isInstanceOf(CyclicBarrier.BrokenBarrierException.class);

    assertThat(barrier.isBroken().evalOrElseThrow()).isTrue();
    assertThat(barrier.getWaiting().evalOrElseThrow()).isZero();
  }

  @Test
  void aBrokenBarrierFailsTheParticipantsThatArriveLater() {
    var barrier = CyclicBarrier.of(2);

    var first = fork(barrier.await()).evalOrElseThrow();
    awaitWaiting(barrier, 1);
    first.cancel().evalOrElseThrow();

    // a participant that arrives late doesn't wait alone for a generation that will never trip
    assertThatThrownBy(() -> barrier.await().timeout(Delay.ofSeconds(1)).evalOrElseThrow())
        .isInstanceOf(CyclicBarrier.BrokenBarrierException.class);
    assertThatThrownBy(() -> barrier.await().timeout(Delay.ofSeconds(1)).evalOrElseThrow())
        .isInstanceOf(CyclicBarrier.BrokenBarrierException.class);

    assertThat(barrier.isBroken().evalOrElseThrow()).isTrue();
    assertThat(barrier.getWaiting().evalOrElseThrow()).isZero();
  }

  @Test
  void aBrokenBarrierCanBeUsedAgainAfterAReset() {
    var barrier = CyclicBarrier.of(3);

    var first = fork(barrier.await()).evalOrElseThrow();
    awaitWaiting(barrier, 1);
    first.cancel().evalOrElseThrow();

    barrier.reset().evalOrElseThrow();

    assertThat(barrier.isBroken().evalOrElseThrow()).isFalse();
    runGeneration(barrier);
    runGeneration(barrier);
    assertThat(barrier.getWaiting().evalOrElseThrow()).isZero();
  }

  @Test
  void resetFailsTheParticipantsThatAreWaiting() {
    var barrier = CyclicBarrier.of(3);
    assertThat(barrier.isBroken().evalOrElseThrow()).isFalse();

    var first = fork(barrier.await()).evalOrElseThrow();
    var second = fork(barrier.await()).evalOrElseThrow();
    awaitWaiting(barrier, 2);

    barrier.reset().evalOrElseThrow();

    assertThatThrownBy(() -> first.join().timeout(Delay.ofSeconds(2)).evalOrElseThrow())
        .isInstanceOf(CyclicBarrier.BrokenBarrierException.class);
    assertThatThrownBy(() -> second.join().timeout(Delay.ofSeconds(2)).evalOrElseThrow())
        .isInstanceOf(CyclicBarrier.BrokenBarrierException.class);
    // the reset starts a new generation, that isn't broken
    assertThat(barrier.isBroken().evalOrElseThrow()).isFalse();
    runGeneration(barrier);
  }

  @Test
  void aNewGenerationCanTripRightAfterAReset() {
    var barrier = CyclicBarrier.of(3);

    var first = fork(barrier.await()).evalOrElseThrow();
    awaitWaiting(barrier, 1);

    barrier.reset().evalOrElseThrow();

    // the new generation trips, whether or not the first one has already seen the reset
    runGeneration(barrier);

    assertThatThrownBy(() -> first.join().timeout(Delay.ofSeconds(2)).evalOrElseThrow())
        .isInstanceOf(CyclicBarrier.BrokenBarrierException.class);
    assertThat(barrier.isBroken().evalOrElseThrow()).isFalse();
    assertThat(barrier.getWaiting().evalOrElseThrow()).isZero();
  }

  @Test
  void resetOnAnUnusedBarrierKeepsItUsable() {
    var barrier = CyclicBarrier.of(3);

    barrier.reset().evalOrElseThrow();

    assertThat(barrier.isBroken().evalOrElseThrow()).isFalse();
    assertThat(barrier.getWaiting().evalOrElseThrow()).isZero();
    runGeneration(barrier);
  }

  @Test
  void toStringWorksInTheFinalizerOfACancelledProgram() {
    var barrier = CyclicBarrier.of(2);
    var description = new AtomicReference<String>();
    // a finalizer is a usual place to log, and it runs when the program has already been cancelled
    var program = ensuring(barrier.await(), task(() -> description.set(barrier.toString())));

    var fiber = fork(program).evalOrElseThrow();
    awaitWaiting(barrier, 1);
    fiber.cancel().evalOrElseThrow();

    assertThat(description).hasValue("CyclicBarrier[parties=2, waiting=0, broken=true]");
  }

  @RepeatedTest(500)
  void aParticipantCancelledWhileItsGenerationTripsDoesNotBreakIt() {
    var barrier = CyclicBarrier.of(3);

    var first = fork(barrier.await()).evalOrElseThrow();
    var second = fork(barrier.await()).evalOrElseThrow();

    awaitWaiting(barrier, 2);

    // the cancellation of the first one races with the arrival of the last one
    var last = fork(barrier.await()).evalOrElseThrow();
    first.cancel().evalOrElseThrow();

    if (barrier.isBroken().evalOrElseThrow()) {
      // the first one was cancelled before the last one arrived: nobody passes
      assertThatThrownBy(() -> second.join().timeout(Delay.ofSeconds(2)).evalOrElseThrow())
          .isInstanceOf(CyclicBarrier.BrokenBarrierException.class);
      assertThatThrownBy(() -> last.join().timeout(Delay.ofSeconds(2)).evalOrElseThrow())
          .isInstanceOf(CyclicBarrier.BrokenBarrierException.class);
      barrier.reset().evalOrElseThrow();
    } else {
      // the generation tripped: the late cancellation of the first one doesn't break it
      assertThat(second.join().timeout(Delay.ofSeconds(2)).evalOrElseThrow()).isEqualTo(Unit.unit());
      assertThat(last.join().timeout(Delay.ofSeconds(2)).evalOrElseThrow()).isEqualTo(Unit.unit());
    }
    // nor the next one
    runGeneration(barrier);
    assertThat(barrier.getWaiting().evalOrElseThrow()).isZero();
  }

  private static void runGeneration(CyclicBarrier barrier) {
    var result = parSequence(List.of(
        barrier.await(),
        barrier.await(),
        barrier.await()
    )).evalOrElseThrow();

    assertThat(result).hasSize(3);
  }

  private static void awaitWaiting(CyclicBarrier barrier, int expected) {
    await(barrier::waiting, expected);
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
