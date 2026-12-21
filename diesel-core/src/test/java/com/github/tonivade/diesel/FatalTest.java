/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.chain;
import static com.github.tonivade.diesel.Concurrent.parAll;
import static com.github.tonivade.diesel.Concurrent.parZip;
import static com.github.tonivade.diesel.Program.supply;
import static com.github.tonivade.diesel.Program.task;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

// a regression in the forks would hang instead of failing
@Timeout(value = 10, unit = TimeUnit.SECONDS)
class FatalTest {

  private final AtomicInteger recovered = new AtomicInteger();

  @Test
  void catchAllRecoversFromANonFatalError() {
    var program = Program.<Void, Void, String>supply(() -> {
      throw new AssertionError();
    }).catchAll(_ -> recover());

    assertThat(program.eval()).isEqualTo(Result.success("recovered"));
    assertThat(recovered).hasValue(1);
  }

  @Test
  void catchAllDoesNotRecoverFromAFatalError() {
    var program = Program.<Void, Void, String>supply(() -> {
      throw new StackOverflowError();
    }).catchAll(_ -> recover());

    assertThatThrownBy(program::eval).isInstanceOf(StackOverflowError.class);
    assertThat(recovered).hasValue(0);
  }

  @Test
  void attemptCapturesANonFatalError() {
    var error = new AssertionError();

    var result = Result.attempt(() -> {
      throw error;
    });

    assertThat(result).isEqualTo(Result.failure(error));
  }

  @Test
  void attemptDoesNotCaptureAFatalError() {
    assertThatThrownBy(() -> Result.attempt(() -> {
      throw new StackOverflowError();
    })).isInstanceOf(StackOverflowError.class);
  }

  @Test
  void aFatalErrorInParZipReachesTheParent() {
    var program = parZip(fatal(), Program.<Void, Void, String>success("other"), (a, b) -> a + b);

    assertThatThrownBy(program::eval).isInstanceOf(StackOverflowError.class);
  }

  @Test
  void aFatalErrorInParAllReachesTheParent() {
    var program = parAll(fatal(), Program.<Void, Void, String>success("other"));

    assertThatThrownBy(program::eval).isInstanceOf(StackOverflowError.class);
  }

  @Test
  void aFatalErrorInAMemoizedProgramDoesNotLeaveTheNextEvaluationWaiting() {
    var attempts = new AtomicInteger();
    var program = Program.<Void, Void, String>supply(() -> {
      if (attempts.incrementAndGet() < 3) {
        throw new StackOverflowError();
      }
      return "ok";
    }).memoized();

    assertThatThrownBy(program::eval).isInstanceOf(StackOverflowError.class);
    // the evaluation abandoned before doesn't affect this one
    assertThat(program.evalAsync(null)).failsWithin(Duration.ofSeconds(5))
        .withThrowableOfType(ExecutionException.class)
        .withCauseInstanceOf(StackOverflowError.class);

    // asynchronous, so a regression fails the test instead of waiting forever
    assertThat(program.evalAsync(null)).succeedsWithin(Duration.ofSeconds(5))
        .isEqualTo(Result.success("ok"));
    assertThat(attempts).hasValue(3);
  }

  @Test
  void aFatalErrorInANestedMemoizedProgramDoesNotLeaveEitherOfThemWaiting() {
    var attempts = new AtomicInteger();
    var inner = Program.<Void, Void, String>supply(() -> {
      if (attempts.incrementAndGet() == 1) {
        throw new StackOverflowError();
      }
      return "inner";
    }).memoized();
    var outer = inner.map(value -> "outer " + value).memoized();

    assertThatThrownBy(outer::eval).isInstanceOf(StackOverflowError.class);

    // both were running in the same evaluation, so both have to try again
    assertThat(outer.evalAsync(null)).succeedsWithin(Duration.ofSeconds(5))
        .isEqualTo(Result.success("outer inner"));
    assertThat(inner.evalAsync(null)).succeedsWithin(Duration.ofSeconds(5))
        .isEqualTo(Result.success("inner"));
    assertThat(attempts).hasValue(2);
  }

  @Test
  void anEvaluationWaitingForAMemoizedProgramFailsWithTheFatalErrorOfTheOneThatRunsIt() {
    var running = new CompletableFuture<Void>();
    var gate = new CompletableFuture<Void>();
    var program = Program.<Void, Void, String>supply(() -> {
      running.complete(null);
      gate.join();
      throw new StackOverflowError();
    }).memoized();

    var leader = program.evalAsync(null);
    running.join();
    // the program is already running, so this evaluation waits for the other one
    var waiting = program.evalAsync(null);
    gate.complete(null);

    assertThat(leader).failsWithin(Duration.ofSeconds(5))
        .withThrowableOfType(ExecutionException.class)
        .withCauseInstanceOf(StackOverflowError.class);
    assertThat(waiting).failsWithin(Duration.ofSeconds(5))
        .withThrowableOfType(ExecutionException.class)
        .withCauseInstanceOf(StackOverflowError.class);
  }

  @Test
  void theEvaluationsWaitingForANestedMemoizedProgramFailWithTheFatalErrorAtBothLevels() throws Exception {
    var attempts = new AtomicInteger();
    var running = new CompletableFuture<Void>();
    var gate = new CompletableFuture<Void>();
    var inner = Program.<Void, Void, String>supply(() -> {
      attempts.incrementAndGet();
      running.complete(null);
      gate.join();
      throw new StackOverflowError();
    }).memoized();
    var outer = inner.map(value -> "outer " + value).memoized();

    var leader = outer.evalAsync(null);
    running.join();
    // both programs are already running in the leader, so these evaluations wait for it
    var waitingOuter = outer.evalAsync(null);
    var waitingInner = inner.evalAsync(null);
    // there's no way to know when they're waiting: give them time to get there
    Thread.sleep(100);
    gate.complete(null);

    for (var evaluation : List.of(leader, waitingOuter, waitingInner)) {
      assertThat(evaluation).failsWithin(Duration.ofSeconds(5))
          .withThrowableOfType(ExecutionException.class)
          .withCauseInstanceOf(StackOverflowError.class);
    }
    // nobody ran the program again: the waiting evaluations got the error of the leader
    assertThat(attempts).hasValue(1);
  }

  private Program<Void, Void, String> recover() {
    return chain(task(recovered::incrementAndGet), _ -> "recovered");
  }

  private static Program<Void, Void, String> fatal() {
    return supply(() -> {
      throw new StackOverflowError();
    });
  }
}
