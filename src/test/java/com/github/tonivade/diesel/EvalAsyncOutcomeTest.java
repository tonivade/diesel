/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.ensuring;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Concurrent.fork;
import static com.github.tonivade.diesel.Program.never;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.task;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(value = 10, unit = TimeUnit.SECONDS)
class EvalAsyncOutcomeTest {

  @Test
  void receivesTheValueOfTheProgram() {
    var outcome = new CompletableFuture<Outcome<Void, Integer>>();

    Program.<Void, Void, Integer>success(42).evalAsyncOutcome(outcome::complete);

    assertThat(get(outcome)).isEqualTo(Outcome.succeeded(42));
  }

  @Test
  void receivesTypedFailuresAsFailed() {
    var outcome = new CompletableFuture<Outcome<String, Integer>>();

    Program.<Void, String, Integer>failure("error").evalAsyncOutcome(outcome::complete);

    assertThat(get(outcome)).isEqualTo(Outcome.failed("error"));
  }

  @Test
  void evaluatesTheProgramWithTheProvidedState() {
    var outcome = new CompletableFuture<Outcome<Void, String>>();

    Program.<String, Void, String>access(state -> state).evalAsyncOutcome("diesel", outcome::complete);

    assertThat(get(outcome)).isEqualTo(Outcome.succeeded("diesel"));
  }

  @Test
  void receivesExceptionsAsErrored() {
    var outcome = new CompletableFuture<Outcome<Void, Integer>>();

    Program.<Void, Void, Integer>raise(IllegalStateException::new).evalAsyncOutcome(outcome::complete);

    assertThat(get(outcome)).isInstanceOfSatisfying(Outcome.Errored.class,
        errored -> assertThat(errored.exception()).isInstanceOf(IllegalStateException.class));
  }

  @Test
  void aCancellationExceptionThrownByTheProgramIsErroredNotCanceled() {
    var outcome = new CompletableFuture<Outcome<Void, Integer>>();

    Program.<Void, Void, Integer>raise(CancellationException::new).evalAsyncOutcome(outcome::complete);

    assertThat(get(outcome)).isInstanceOfSatisfying(Outcome.Errored.class,
        errored -> assertThat(errored.exception()).isInstanceOf(CancellationException.class));
  }

  @Test
  void receivesCanceledWhenTheFutureIsCancelled() {
    var started = new CountDownLatch(1);
    var outcome = new CompletableFuture<Outcome<Void, Unit>>();
    Program<Void, Void, Unit> program = pipe(task(started::countDown), _ -> never());

    var future = program.evalAsyncOutcome(outcome::complete);
    await(started);
    var _ = CompletableFuture.runAsync(() -> future.cancel(true));

    assertThat(get(outcome)).isEqualTo(Outcome.canceled());
  }

  @Test
  void isCalledOnceAfterTheForksHaveStoppedAndRunTheirFinalizers() throws Exception {
    var childStarted = new CountDownLatch(1);
    var childFinalized = new AtomicBoolean();
    var calls = new AtomicInteger();
    var finalizedWhenCalled = new CompletableFuture<Boolean>();
    Program<Void, Void, Unit> child = ensuring(pipe(task(childStarted::countDown), _ -> never()), task(() -> childFinalized.set(true)));
    // the parent ends while its child is still running
    Program<Void, Void, Unit> parent = pipe(fork(child), _ -> task(() -> await(childStarted)));

    parent.evalAsyncOutcome(_ -> {
      calls.incrementAndGet();
      finalizedWhenCalled.complete(childFinalized.get());
    });

    assertThat(get(finalizedWhenCalled)).isTrue();
    // a second call would come right after the first one, if any
    Thread.sleep(100);
    assertThat(calls).hasValue(1);
  }

  @Test
  void isCalledInTheThreadOfTheExecutorEvenIfTheProgramEndsBeforeEvalAsyncOutcomeReturns() {
    var executorThread = new AtomicReference<Thread>();
    // runs the program in its own thread, and only returns once it has ended
    Executor joining = command -> {
      var thread = Thread.ofPlatform().start(command);
      executorThread.set(thread);
      try {
        thread.join();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new AssertionError(e);
      }
    };
    var thread = new AtomicReference<Thread>();

    success(42).evalAsyncOutcome(null, joining, _ -> thread.set(Thread.currentThread()));

    // the callback was registered before the program started, not after it had ended
    assertThat(thread.get()).isNotNull().isSameAs(executorThread.get());
  }

  @Test
  void aFatalErrorWithAnExecutorThatRunsTheProgramRightAwayIsReceivedAndThrown() {
    var outcome = new AtomicReference<Outcome<Void, Unit>>();

    assertThatThrownBy(() -> Program.<Void, Void>task(() -> {
      throw new StackOverflowError("fatal");
    }).evalAsyncOutcome(null, Runnable::run, outcome::set))
        .isInstanceOf(StackOverflowError.class);

    assertThat(outcome.get()).isInstanceOfSatisfying(Outcome.Errored.class,
        errored -> assertThat(errored.exception()).isInstanceOf(StackOverflowError.class));
  }

  @Test
  void anExecutorThatRejectsTheProgramCallsItRightAwayInTheCallingThread() {
    Executor rejecting = _ -> {
      throw new RejectedExecutionException();
    };
    var caller = Thread.currentThread();
    var outcome = new AtomicReference<Outcome<Void, Integer>>();
    var thread = new AtomicReference<Thread>();

    Program.<Void, Void, Integer>success(42).evalAsyncOutcome(null, rejecting, received -> {
      outcome.set(received);
      thread.set(Thread.currentThread());
    });

    // before evalAsyncOutcome returns
    assertThat(outcome.get()).isInstanceOfSatisfying(Outcome.Errored.class,
        errored -> assertThat(errored.exception()).isInstanceOf(RejectedExecutionException.class));
    assertThat(thread).hasValue(caller);
  }

  @Test
  void aFatalErrorIsReceivedAsErrored() {
    var outcome = new CompletableFuture<Outcome<Void, Unit>>();
    // the interpreter rethrows the fatal error in the thread of the program: keep it quiet
    Executor executor = command -> Thread.ofPlatform().uncaughtExceptionHandler((_, _) -> {}).start(command);

    Program.<Void, Void>task(() -> {
      throw new StackOverflowError("fatal");
    }).evalAsyncOutcome(null, executor, outcome::complete);

    assertThat(get(outcome)).isInstanceOfSatisfying(Outcome.Errored.class,
        errored -> assertThat(errored.exception()).isInstanceOf(StackOverflowError.class));
  }

  @Test
  void anExceptionOfTheCallbackGoesToTheUncaughtExceptionHandlerAndDoesNotChangeTheResult() throws Exception {
    var uncaught = new CompletableFuture<Throwable>();
    var factory = Thread.ofPlatform().uncaughtExceptionHandler((_, error) -> uncaught.complete(error)).factory();
    var error = new IllegalStateException("callback");
    try (var executor = Executors.newSingleThreadExecutor(factory)) {
      var future = success(42).evalAsyncOutcome(null, executor, _ -> {
        throw error;
      });

      assertThat(get(uncaught)).isSameAs(error);
      assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo(Result.success(42));
    }
  }

  @Test
  void cancellingFromTheCallbackDoesNothing() {
    var future = new CompletableFuture<java.util.concurrent.Future<Result<Void, Integer>>>();
    var cancelled = new CompletableFuture<Boolean>();
    var release = new CountDownLatch(1);
    var program = pipe(task(() -> await(release)), _ -> Program.<Void, Void, Integer>success(42));

    future.complete(program.evalAsyncOutcome(_ -> cancelled.complete(future.join().cancel(true))));
    release.countDown();

    assertThat(get(cancelled)).isFalse();
  }

  private static <T> T get(CompletableFuture<T> future) {
    try {
      return future.get(5, TimeUnit.SECONDS);
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(5, TimeUnit.SECONDS)) {
        throw new AssertionError("the latch was never released");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AssertionError(e);
    }
  }
}
