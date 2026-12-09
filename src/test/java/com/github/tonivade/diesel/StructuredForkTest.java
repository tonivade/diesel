/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.ensuring;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Concurrent.fork;
import static com.github.tonivade.diesel.Concurrent.forkDaemon;
import static com.github.tonivade.diesel.Program.never;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.task;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS)
class StructuredForkTest {

  private final ExecutorService singleThread = Executors.newSingleThreadExecutor();

  @AfterEach
  void tearDown() {
    singleThread.shutdownNow();
  }

  @Test
  void aForkLeftRunningIsCancelledWhenItsParentFinishes() {
    var started = new CountDownLatch(1);
    var stopped = new AtomicBoolean();
    Program<Void, Void, Unit> child = ensuring(pipe(task(started::countDown), _ -> never()), task(() -> stopped.set(true)));
    // the parent forks the child and finishes without joining it
    Program<Void, Void, Unit> parent = pipe(fork(child), _ -> task(() -> await(started)));

    pipe(fork(parent), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2))).evalOrElseThrow();

    // join returns once the parent has finished, which now includes stopping its leftover child
    assertThat(stopped).isTrue();
  }

  @Test
  void aForkOfASupervisedProgramDoesNotEscapeTheSupervisor() {
    var started = new CountDownLatch(1);
    var stopped = new AtomicBoolean();
    Program<Void, Void, Unit> child = ensuring(pipe(task(started::countDown), _ -> never()), task(() -> stopped.set(true)));
    Program<Void, Void, Unit> supervised = pipe(fork(child), _ -> task(() -> await(started)));

    var program = Supervisor.<Void, Void>make().use(
        supervisor -> pipe(supervisor.supervise(supervised), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2))));
    program.evalOrElseThrow();

    assertThat(stopped).isTrue();
  }

  @Test
  void aFiberThatEscapesItsParentIsCancelledWhenItsParentFinishes() {
    var started = new CountDownLatch(1);
    var stopped = new AtomicBoolean();
    Program<Void, Void, Unit> child = ensuring(pipe(task(started::countDown), _ -> never()), task(() -> stopped.set(true)));
    // the parent returns the fiber of its child instead of joining it
    Program<Void, Void, Fiber<Void, Unit>> parent = pipe(fork(child), escaped -> pipe(task(() -> await(started)), _ -> success(escaped)));

    var escaped = pipe(fork(parent), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2))).evalOrElseThrow();

    assertThat(stopped).isTrue();
    assertThat(escaped.poll().evalOrElseThrow()).isEqualTo(Optional.of(Outcome.canceled()));
  }

  @Test
  void aDaemonForkOutlivesItsParent() {
    var started = new CountDownLatch(1);
    var stopped = new AtomicBoolean();
    Program<Void, Void, Unit> child = ensuring(pipe(task(started::countDown), _ -> never()), task(() -> stopped.set(true)));
    Program<Void, Void, Fiber<Void, Unit>> parent = pipe(forkDaemon(child), daemon -> pipe(task(() -> await(started)), _ -> success(daemon)));

    var daemon = pipe(fork(parent), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2))).evalOrElseThrow();

    assertThat(stopped).isFalse();
    daemon.cancel().evalOrElseThrow();
    assertThat(stopped).isTrue();
  }

  @Test
  void aParentDoesNotWaitForAForkQueuedBehindItOnASingleThreadExecutor() {
    var ran = new AtomicBoolean();
    // the child can only start when the parent leaves the thread, after it has finished
    Program<Void, Void, Unit> parent = pipe(fork(task(() -> ran.set(true)), singleThread), _ -> Program.unit());

    var program = pipe(fork(parent, singleThread), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2)));

    assertThat(program.evalOrElseThrow()).isEqualTo(Unit.unit());
    // cancelled before it started, so it never runs
    assertThat(ran).isFalse();
  }

  @Test
  void aJoinedChildDoesNotWaitForAGrandchildQueuedBehindTheParentOnASingleThreadExecutor() {
    var ran = new AtomicBoolean();
    // the grandchild is queued behind the parent, that keeps the thread while it joins the child
    Program<Void, Void, Unit> child = pipe(fork(task(() -> ran.set(true)), singleThread), _ -> Program.unit());
    Program<Void, Void, Unit> parent = pipe(fork(child), Fiber::join);

    var program = pipe(fork(parent, singleThread), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2)));

    assertThat(program.evalOrElseThrow()).isEqualTo(Unit.unit());
    assertThat(ran).isFalse();
  }

  @Test
  void aForkRunningOnASingleThreadExecutorIsCancelledWhenItsParentFinishes() {
    var started = new CountDownLatch(1);
    var stopped = new AtomicBoolean();
    Program<Void, Void, Unit> child = ensuring(pipe(task(started::countDown), _ -> never()), task(() -> stopped.set(true)));
    Program<Void, Void, Unit> parent = pipe(fork(child, singleThread), _ -> task(() -> await(started)));

    pipe(fork(parent), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2))).evalOrElseThrow();

    assertThat(stopped).isTrue();
    // the thread has been released
    var other = pipe(fork(success(7), singleThread), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2)));
    assertThat(other.evalOrElseThrow()).isEqualTo(7);
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(2, TimeUnit.SECONDS)) {
        throw new AssertionError("the child never started");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
