/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.ensuring;
import static com.github.tonivade.diesel.Combine.onExit;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Combine.traverse;
import static com.github.tonivade.diesel.Concurrent.fork;
import static com.github.tonivade.diesel.Concurrent.forkDaemon;
import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.never;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.task;
import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS)
class StructuredForkTest {

  private final ExecutorService singleThread = Executors.newSingleThreadExecutor();
  // a program that outlives the one that started it, stopped after the test even if it fails
  private final AtomicReference<Fiber<Void, Unit>> escaped = new AtomicReference<>();

  @AfterEach
  void tearDown() {
    var fiber = escaped.get();
    if (fiber != null) {
      fiber.cancel().evalOrElseThrow();
    }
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
    Program<Void, Void, Fiber<Void, Unit>> parent = pipe(fork(child), leftover -> pipe(task(() -> await(started)), _ -> success(leftover)));

    var leftover = pipe(fork(parent), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2))).evalOrElseThrow();

    assertThat(stopped).isTrue();
    assertThat(leftover.poll().evalOrElseThrow()).isEqualTo(Optional.of(Outcome.canceled()));
  }

  @Test
  void aDaemonForkOutlivesItsParent() {
    var started = new CountDownLatch(1);
    var stopped = new AtomicBoolean();
    Program<Void, Void, Unit> child = ensuring(pipe(task(started::countDown), _ -> never()), task(() -> stopped.set(true)));
    Program<Void, Void, Fiber<Void, Unit>> parent = pipe(
        forkDaemon(child),
        daemon -> pipe(task(() -> escaped.set(daemon)), _ -> task(() -> await(started)), _ -> success(daemon)));

    var daemon = pipe(fork(parent), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2))).evalOrElseThrow();

    assertThat(stopped).isFalse();
    daemon.cancel().evalOrElseThrow();
    assertThat(stopped).isTrue();
  }

  @Test
  void aDaemonForkedOnAnExecutorRunsThereAndOutlivesItsParent() {
    var started = new CountDownLatch(1);
    var stopped = new AtomicBoolean();
    var executed = new AtomicInteger();
    Executor executor = command -> {
      executed.incrementAndGet();
      singleThread.execute(command);
    };
    Program<Void, Void, Unit> daemon = ensuring(pipe(task(started::countDown), _ -> never()), task(() -> stopped.set(true)));
    Program<Void, Void, Unit> parent = pipe(
        forkDaemon(daemon, executor),
        fiber -> task(() -> escaped.set(fiber)),
        _ -> task(() -> await(started)));

    pipe(fork(parent), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2))).evalOrElseThrow();

    // the parent has finished, but the daemon keeps running in the given executor
    assertThat(executed).hasValue(1);
    assertThat(stopped).isFalse();
    var fiber = requireNonNull(escaped.get());
    assertThat(fiber.poll().evalOrElseThrow()).isEmpty();
    fiber.cancel().evalOrElseThrow();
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

  @Test
  void theForksOfAForkAreCancelledWhenTheParentFinishes() {
    var started = new CountDownLatch(2);
    var stopped = new AtomicInteger();
    Program<Void, Void, Unit> grandchild = ensuring(pipe(task(started::countDown), _ -> never()), task(stopped::incrementAndGet));
    // the child keeps running after forking the grandchild, so the grandchild is only stopped through it
    Program<Void, Void, Unit> child = ensuring(pipe(fork(grandchild), _ -> task(started::countDown), _ -> never()), task(stopped::incrementAndGet));
    Program<Void, Void, Unit> parent = pipe(fork(child), _ -> task(() -> await(started)));

    pipe(fork(parent), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2))).evalOrElseThrow();

    assertThat(stopped).hasValue(2);
  }

  @Test
  void aFailingChildDoesNotFailItsParent() {
    Program<Void, String, Unit> child = failure("error");
    // the parent waits until the child has failed, without joining it
    Program<Void, String, Fiber<String, Unit>> parent = pipe(fork(child), fiber -> pipe(task(() -> awaitDone(fiber)), _ -> success(fiber)));

    var failing = pipe(fork(parent), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2))).evalOrElseThrow();

    // the parent succeeds, and the error is still in the fiber of the child
    assertThat(failing.poll().evalOrElseThrow()).isEqualTo(Optional.of(Outcome.failed("error")));
  }

  @Test
  void aForkInTheFinalizerOfAChildIsNotCancelledWhenTheParentFinishes() {
    var started = new CountDownLatch(1);
    var escapedStarted = new CountDownLatch(1);
    Program<Void, Void, Unit> background = pipe(task(escapedStarted::countDown), _ -> never());
    // the finalizer runs in an uncancelable region, so its fork has no parent
    Program<Void, Void, Unit> child = ensuring(pipe(task(started::countDown), _ -> never()), pipe(fork(background), fiber -> task(() -> escaped.set(fiber))));
    Program<Void, Void, Unit> parent = pipe(fork(child), _ -> task(() -> await(started)));

    pipe(fork(parent), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2))).evalOrElseThrow();

    var fiber = requireNonNull(escaped.get());
    await(escapedStarted);
    assertThat(fiber.poll().evalOrElseThrow()).isEmpty();
    fiber.cancel().evalOrElseThrow();
  }

  @Test
  void aDaemonJoinedByItsParentIsNotCancelledWithIt() {
    var started = new CountDownLatch(1);
    var joining = new CountDownLatch(1);
    var stopped = new AtomicBoolean();
    Program<Void, Void, Unit> daemon = ensuring(pipe(task(started::countDown), _ -> never()), task(() -> stopped.set(true)));
    Program<Void, Void, Unit> parent = pipe(
        forkDaemon(daemon),
        fiber -> pipe(task(() -> escaped.set(fiber)), _ -> task(joining::countDown), _ -> fiber.join()));

    var parentFiber = fork(parent).evalOrElseThrow();
    await(started);
    await(joining);
    parentFiber.cancel().evalOrElseThrow();

    // the cancellation stops the parent waiting, but not the daemon it waits for
    assertThat(parentFiber.poll().evalOrElseThrow()).isEqualTo(Optional.of(Outcome.canceled()));
    var fiber = requireNonNull(escaped.get());
    assertThat(fiber.poll().evalOrElseThrow()).isEmpty();
    assertThat(stopped).isFalse();
    fiber.cancel().evalOrElseThrow();
    assertThat(stopped).isTrue();
  }

  @Test
  void aDaemonIsNotCancelledWithItsParent() {
    var started = new CountDownLatch(1);
    var forked = new CountDownLatch(1);
    var stopped = new AtomicBoolean();
    Program<Void, Void, Unit> daemon = ensuring(pipe(task(started::countDown), _ -> never()), task(() -> stopped.set(true)));
    Program<Void, Void, Unit> parent = pipe(
        forkDaemon(daemon),
        fiber -> task(() -> escaped.set(fiber)),
        _ -> task(forked::countDown),
        _ -> never());

    var parentFiber = fork(parent).evalOrElseThrow();
    await(started);
    await(forked);
    parentFiber.cancel().evalOrElseThrow();

    assertThat(stopped).isFalse();
    var fiber = requireNonNull(escaped.get());
    fiber.cancel().evalOrElseThrow();
    assertThat(stopped).isTrue();
  }

  @Test
  void aDaemonForkedByASupervisedProgramOutlivesTheSupervisor() {
    var started = new CountDownLatch(1);
    var stopped = new AtomicBoolean();
    Program<Void, Void, Unit> daemon = ensuring(pipe(task(started::countDown), _ -> never()), task(() -> stopped.set(true)));
    Program<Void, Void, Unit> supervised = pipe(forkDaemon(daemon), fiber -> task(() -> escaped.set(fiber)), _ -> task(() -> await(started)));

    Supervisor.<Void, Void>make().use(
        supervisor -> pipe(supervisor.supervise(supervised), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2))))
        .evalOrElseThrow();

    // the supervisor has been released, but it never had the daemon
    assertThat(stopped).isFalse();
    var fiber = requireNonNull(escaped.get());
    fiber.cancel().evalOrElseThrow();
    assertThat(stopped).isTrue();
  }

  @Test
  void aSupervisedProgramLeavesNothingInTheSupervisorWhenItsForksAreCancelled() {
    var started = new CountDownLatch(4);
    Program<Void, Void, Unit> grandchild = pipe(task(started::countDown), _ -> never());
    Program<Void, Void, Unit> child = pipe(fork(grandchild), _ -> task(started::countDown), _ -> never());
    Program<Void, Void, Unit> supervised = pipe(fork(child), _ -> fork(child), _ -> task(() -> await(started)));

    Supervisor.<Void, Void>make().use(
        supervisor -> pipe(
            supervisor.supervise(supervised),
            fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2)),
            _ -> task(() -> {
              awaitZero(supervisor::running);
              awaitZero(supervisor::listening);
            })))
        .evalOrElseThrow();
  }

  @Test
  void aParentDoesNotWaitForSeveralForksQueuedBehindItOnASingleThreadExecutor() {
    var ran = new AtomicInteger();
    Program<Void, Void, Unit> parent = pipe(
        traverse(_ -> fork(task(ran::incrementAndGet), singleThread), List.of(1, 2, 3, 4, 5)),
        _ -> Program.unit());

    var program = pipe(fork(parent, singleThread), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2)));

    assertThat(program.evalOrElseThrow()).isEqualTo(Unit.unit());
    assertThat(ran).hasValue(0);
    // the cancelled forks don't keep the thread
    var other = pipe(fork(success(7), singleThread), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2)));
    assertThat(other.evalOrElseThrow()).isEqualTo(7);
  }

  @Test
  void aChildStillRunningItsFinalizerWhenItsParentFinishesIsCancelled() {
    var finalizing = new CountDownLatch(1);
    var finalized = new AtomicBoolean();
    var child = new AtomicReference<Fiber<Void, String>>();
    // the body finishes right away, and the finalizer waits until the parent, when it finishes,
    // cancels the child
    Program<Void, Void, String> body = onExit(success("done"), _ -> task(() -> {
      finalizing.countDown();
      awaitCancelled(CancelToken.current());
      finalized.set(true);
    }));
    Program<Void, Void, Unit> parent = pipe(fork(body), fiber -> task(() -> child.set(fiber)), _ -> task(() -> await(finalizing)));

    pipe(fork(parent), fiber -> fiber.<Void>join().timeout(Delay.ofSeconds(2))).evalOrElseThrow();

    // the finalizer has run in full, but the result of the body is lost
    assertThat(finalized).isTrue();
    assertThat(requireNonNull(child.get()).poll().evalOrElseThrow()).isEqualTo(Optional.of(Outcome.canceled()));
  }

  private static void awaitCancelled(CancelToken token) {
    var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
    while (!token.isCancelled()) {
      if (System.nanoTime() > deadline) {
        throw new AssertionError("the program was never cancelled");
      }
      Thread.onSpinWait();
    }
  }

  private static void awaitDone(Fiber<?, ?> fiber) {
    var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
    while (fiber.poll().evalOrElseThrow().isEmpty()) {
      if (System.nanoTime() > deadline) {
        throw new AssertionError("the fiber never finished");
      }
      Thread.onSpinWait();
    }
  }

  private static void awaitZero(IntSupplier count) {
    var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
    while (count.getAsInt() > 0) {
      if (System.nanoTime() > deadline) {
        throw new AssertionError("still " + count.getAsInt() + " left");
      }
      Thread.onSpinWait();
    }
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
