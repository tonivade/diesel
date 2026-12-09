/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.delayed;
import static com.github.tonivade.diesel.Combine.ensuring;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Combine.traverse;
import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.never;
import static com.github.tonivade.diesel.Program.raise;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.supply;
import static com.github.tonivade.diesel.Program.task;
import static com.github.tonivade.diesel.Tuple2.tuple;
import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tonivade.diesel.Supervisor.SupervisorClosedException;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntSupplier;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS)
class SupervisorTest {

  @Test
  void joinsTheResultOfASupervisedProgram() {
    var program = Supervisor.make().use(
        supervisor -> pipe(supervisor.supervise(success(42)), Fiber::join));

    assertThat(program.evalOrElseThrow()).isEqualTo(42);
  }

  @Test
  void releaseCancelsTheRunningProgramsAndWaitsForTheirFinalizers() {
    var started = new CountDownLatch(1);
    var finalized = new AtomicBoolean();
    var running = ensuring(
        pipe(task(started::countDown), _ -> never()),
        task(() -> finalized.set(true)));

    var program = Supervisor.make().use(
        supervisor -> pipe(supervisor.supervise(running), _ -> task(() -> await(started))));

    program.evalOrElseThrow();

    assertThat(finalized).isTrue();
  }

  @Test
  void pollReturnsCanceledWhenTheReleaseCancelsTheProgram() {
    var started = new CountDownLatch(1);
    var fiber = Supervisor.make().use(
        supervisor -> pipe(
            supervisor.supervise(pipe(task(started::countDown), _ -> never())),
            running -> pipe(task(() -> await(started)), _ -> success(running))))
        .evalOrElseThrow();

    assertThat(fiber.poll().evalOrElseThrow()).isEqualTo(Optional.of(Outcome.canceled()));
  }

  @Test
  void releaseWaitsForTheRunningProgramsWithAwait() {
    var done = new AtomicBoolean();
    var running = delayed(Delay.ofMillis(200), task(() -> done.set(true)));

    var program = Supervisor.make(true).use(
        supervisor -> pipe(supervisor.supervise(running), _ -> Program.unit()));

    program.evalOrElseThrow();

    assertThat(done).isTrue();
  }

  @Test
  void aSupervisedProgramOutlivesTheCancelledProgramThatStartedIt() {
    var started = new CountDownLatch(1);
    var supervised = new AtomicReference<Fiber<Void, Unit>>();
    Program<Void, Void, Unit> running = never();

    var program = Supervisor.<Void, Void>make().use(
        supervisor -> pipe(
            pipe(
                supervisor.supervise(running),
                fiber -> pipe(task(() -> supervised.set(fiber)), _ -> task(started::countDown), _ -> never())).fork(),
            caller -> pipe(
                task(() -> await(started)),
                _ -> caller.cancel(),
                _ -> requireNonNull(supervised.get()).poll())));

    assertThat(program.evalOrElseThrow()).isEmpty();
  }

  @Test
  void errorsOfSupervisedProgramsDontAffectTheSupervisorNorTheOtherPrograms() {
    var failed = new AtomicReference<Fiber<String, Unit>>();
    var errored = new AtomicReference<Fiber<String, Unit>>();
    Program<Void, String, Unit> failing = failure("error");
    Program<Void, String, Unit> throwing = raise(IllegalStateException::new);

    // with await, the release waits for the failing programs, so they have finished when it ends
    var program = Supervisor.<Void, String>make(true).use(
        supervisor -> pipe(
            supervisor.supervise(failing),
            first -> pipe(task(() -> failed.set(first)), _ -> supervisor.supervise(throwing)),
            second -> pipe(task(() -> errored.set(second)), _ -> supervisor.supervise(success(42))),
            Fiber::join));

    assertThat(program.evalOrElseThrow()).isEqualTo(42);
    assertThat(requireNonNull(failed.get()).poll().evalOrElseThrow())
        .isEqualTo(Optional.of(Outcome.failed("error")));
    assertThat(requireNonNull(errored.get()).poll().evalOrElseThrow())
        .hasValueSatisfying(outcome -> assertThat(outcome).isInstanceOfSatisfying(
            Outcome.Errored.class, e -> assertThat(e.exception()).isInstanceOf(IllegalStateException.class)));
  }

  @Test
  void releaseWithAwaitRunsInFullWhenTheProgramThatUsesTheSupervisorIsCancelled() {
    var started = new CountDownLatch(1);
    var done = new AtomicBoolean();
    var work = pipe(task(started::countDown), _ -> delayed(Delay.ofMillis(200), task(() -> done.set(true))));

    var program = pipe(
        Supervisor.make(true).use(supervisor -> pipe(supervisor.supervise(work), _ -> never())).fork(),
        user -> pipe(task(() -> await(started)), _ -> user.cancel()));

    program.evalOrElseThrow();

    // cancel waits until the cancelled program has stopped, release included
    assertThat(done).isTrue();
  }

  @Test
  void superviseFailsAfterTheRelease() {
    var leaked = new AtomicReference<Supervisor>();
    Supervisor.make().use(supervisor -> task(() -> leaked.set(supervisor))).evalOrElseThrow();

    var program = requireNonNull(leaked.get()).supervise(Program.unit());

    assertThatThrownBy(program::evalOrElseThrow).isInstanceOf(SupervisorClosedException.class);
  }

  @Test
  void runsTheProgramInTheGivenExecutor() {
    try (var executor = Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "custom"))) {
      var program = Supervisor.make().use(
          supervisor -> pipe(
              supervisor.supervise(Program.supply(() -> Thread.currentThread().getName()), executor),
              Fiber::join));

      assertThat(program.evalOrElseThrow()).isEqualTo("custom");
    }
  }

  @Test
  void theFiberFailsIfTheGivenExecutorRejectsTheProgram() {
    Executor rejecting = _ -> {
      throw new RejectedExecutionException();
    };

    var program = Supervisor.make().use(
        supervisor -> pipe(supervisor.supervise(Program.unit(), rejecting), Fiber::join));

    assertThatThrownBy(program::evalOrElseThrow).isInstanceOf(RejectedExecutionException.class);
  }

  @Test
  void releaseWithAwaitWaitsForEveryProgramAdmittedWhileItCloses() throws InterruptedException {
    for (int i = 0; i < 200; i++) {
      var admitted = new AtomicInteger();
      var completed = new AtomicInteger();
      var cancelled = new AtomicInteger();
      var supervising = new AtomicReference<Thread>();
      var unexpected = new AtomicReference<Throwable>();
      var firstAdmitted = new CountDownLatch(1);
      var work = Combine.onCancel(
          delayed(Delay.ofMillis(1), task(completed::incrementAndGet)),
          task(cancelled::incrementAndGet));

      Supervisor.make(true).use(supervisor -> task(() -> {
        // supervises from another thread until the release rejects it, racing with the release
        supervising.set(Thread.ofPlatform().start(() -> {
          try {
            while (true) {
              supervisor.supervise(work).evalOrElseThrow();
              admitted.incrementAndGet();
              firstAdmitted.countDown();
            }
          } catch (SupervisorClosedException e) {
            // released: no more admissions
          } catch (Throwable e) {
            unexpected.set(e);
          } finally {
            // never leaves the release waiting, even if the first admission fails
            firstAdmitted.countDown();
          }
        }));
        // the release starts only once the loop is admitting programs
        await(firstAdmitted);
      })).evalOrElseThrow();
      requireNonNull(supervising.get()).join();

      assertThat(unexpected).as("unexpected error in iteration %s", i).hasNullValue();

      assertThat(cancelled).as("cancelled in iteration %s", i).hasValue(0);
      assertThat(completed).as("completed in iteration %s", i).hasValue(admitted.get());
    }
  }

  @Test
  void anOpenSupervisorDoesNotKeepTheProgramsThatHaveFinished() {
    Program<Void, String, Unit> succeeding = Program.unit();
    Program<Void, String, Unit> failing = failure("error");
    Program<Void, String, Unit> throwing = raise(IllegalStateException::new);
    Program<Void, String, Unit> running = never();
    var programs = List.of(succeeding, failing, throwing, running);

    var program = Supervisor.<Void, String>make().use(
        supervisor -> pipe(
            traverse(
                i -> {
                  var fiber = supervisor.supervise(programs.get(i % 4));
                  // the ones that never finish are cancelled, some of them before they start
                  return i % 4 == 3 ? pipe(fiber, f -> pipe(f.cancel(), _ -> success(f))) : fiber;
                },
                IntStream.range(0, 1000).boxed().toList()),
            // still open: all of them have finished, so nothing must be left in the supervisor
            _ -> supply(() -> {
              awaitZero(supervisor::running);
              awaitZero(supervisor::listening);
              return tuple(supervisor.running(), supervisor.listening());
            })));

    assertThat(program.evalOrElseThrow()).isEqualTo(tuple(0, 0));
  }

  // the fibers leave the supervisor right after they complete, maybe after the program that
  // waited for them has continued
  private static void awaitZero(IntSupplier count) {
    var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (count.getAsInt() > 0) {
      if (System.nanoTime() > deadline) {
        throw new AssertionError("still " + count.getAsInt() + " left in the supervisor");
      }
      Thread.onSpinWait();
    }
  }

  private static void await(CountDownLatch latch) {
    try {
      latch.await();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
