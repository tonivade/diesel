/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.bracket;
import static com.github.tonivade.diesel.Combine.bracketCase;
import static com.github.tonivade.diesel.Combine.delayed;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Combine.recover;
import static com.github.tonivade.diesel.Combine.zip;
import static com.github.tonivade.diesel.Program.accessResult;
import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.interruptibleTask;
import static com.github.tonivade.diesel.Program.memoizeRecursive;
import static com.github.tonivade.diesel.Program.never;
import static com.github.tonivade.diesel.Program.raise;
import static com.github.tonivade.diesel.Program.recursive;
import static com.github.tonivade.diesel.Program.sleep;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.supply;
import static com.github.tonivade.diesel.Program.suspend;
import static com.github.tonivade.diesel.Program.task;
import static com.github.tonivade.diesel.Program.unit;
import static java.util.function.Function.identity;
import static java.util.function.Predicate.not;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.tonivade.diesel.ProgramTest.TestDsl.UnknownError;
import com.github.tonivade.diesel.test.TestClock;

import java.io.IOException;
import java.math.BigInteger;
import java.time.Duration;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoSettings;

@MockitoSettings
class ProgramTest {

  private final TestClock clock = TestClock.create();

  @Test
  void shouldRepeat(@Mock TestDsl.Service service) {
    when(service.operation()).thenReturn(Result.success(1));

    newOperation().repeat(3).eval(service);

    verify(service, times(4)).operation();
  }

  @Test
  void shouldRetry(@Mock TestDsl.Service service) {
    when(service.operation()).thenReturn(Result.failure(newUnknownError()));

    newOperation().retry(3).eval(service);

    verify(service, times(4)).operation();
  }

  @Test
  void shouldRetryOnlyIfFails(@Mock TestDsl.Service service) {
    when(service.operation())
      .thenReturn(Result.failure(newUnknownError()))
      .thenReturn(Result.success(1));

    newOperation().retry(3).eval(service);

    verify(service, times(2)).operation();
  }

  @Test
  void shouldBeStackSafety() {
    var sum = safeSum(100_000, 0);

    var result = sum.evalOrElseThrow();

    assertThat(result).isEqualTo(705082704);
  }

  @Test
  void shouldBeStackSafetyRecursive() {
    record Input(int n, int sum) {};

    Function<Input, Program<Void, Void, Integer>> program = recursive((self, input) -> {
      if (input.n == 0) {
        return success(input.sum);
      }
      return self.apply(new Input(input.n - 1, input.sum + input.n));
    });

    var result = program.apply(new Input(100_000, 0)).evalOrElseThrow();

    assertThat(result).isEqualTo(705082704);
  }

  @Test
  void shouldGenerateFibSequence() {
    assertThat(fib(0).evalOrElseThrow()).isEqualTo(1);
    assertThat(fib(1).evalOrElseThrow()).isEqualTo(1);
    assertThat(fib(2).evalOrElseThrow()).isEqualTo(2);
    assertThat(fib(3).evalOrElseThrow()).isEqualTo(3);
    assertThat(fib(4).evalOrElseThrow()).isEqualTo(5);
    assertThat(fib(5).evalOrElseThrow()).isEqualTo(8);
    assertThat(fib(6).evalOrElseThrow()).isEqualTo(13);
    assertThat(fib(7).evalOrElseThrow()).isEqualTo(21);
    assertThat(fib(8).evalOrElseThrow()).isEqualTo(34);
    assertThat(fib(9).evalOrElseThrow()).isEqualTo(55);
    assertThat(fib(10).evalOrElseThrow()).isEqualTo(89);
    assertThat(fib(20).evalOrElseThrow()).isEqualTo(10946);
    assertThat(fib(21).evalOrElseThrow()).isEqualTo(17711);
    assertThat(fib(22).evalOrElseThrow()).isEqualTo(28657);
  }

  @Test
  void shouldGenerateFibSequenceWithMemoization() {
    assertThat(fibMemoized.apply(BigInteger.ZERO).evalOrElseThrow()).isEqualTo(BigInteger.ONE);
    assertThat(fibMemoized.apply(BigInteger.ONE).evalOrElseThrow()).isEqualTo(BigInteger.ONE);
    assertThat(fibMemoized.apply(BigInteger.valueOf(2)).evalOrElseThrow()).isEqualTo(BigInteger.valueOf(2));
    assertThat(fibMemoized.apply(BigInteger.valueOf(3)).evalOrElseThrow()).isEqualTo(BigInteger.valueOf(3));
    assertThat(fibMemoized.apply(BigInteger.valueOf(4)).evalOrElseThrow()).isEqualTo(BigInteger.valueOf(5));
    assertThat(fibMemoized.apply(BigInteger.valueOf(5)).evalOrElseThrow()).isEqualTo(BigInteger.valueOf(8));
    assertThat(fibMemoized.apply(BigInteger.valueOf(6)).evalOrElseThrow()).isEqualTo(BigInteger.valueOf(13));
    assertThat(fibMemoized.apply(BigInteger.valueOf(7)).evalOrElseThrow()).isEqualTo(BigInteger.valueOf(21));
    assertThat(fibMemoized.apply(BigInteger.valueOf(8)).evalOrElseThrow()).isEqualTo(BigInteger.valueOf(34));
    assertThat(fibMemoized.apply(BigInteger.valueOf(9)).evalOrElseThrow()).isEqualTo(BigInteger.valueOf(55));
    assertThat(fibMemoized.apply(BigInteger.valueOf(10)).evalOrElseThrow()).isEqualTo(BigInteger.valueOf(89));
    assertThat(fibMemoized.apply(BigInteger.valueOf(20)).evalOrElseThrow()).isEqualTo(BigInteger.valueOf(10946));
    assertThat(fibMemoized.apply(BigInteger.valueOf(21)).evalOrElseThrow()).isEqualTo(BigInteger.valueOf(17711));
    assertThat(fibMemoized.apply(BigInteger.valueOf(22)).evalOrElseThrow()).isEqualTo(BigInteger.valueOf(28657));
  }

  @Test
  void shouldGenerateBigFibSequenceWithMemoization() {
    assertThat(fibMemoized.apply(BigInteger.valueOf(9999)).evalOrElseThrow().toString())
      .hasSize(2090);
  }

  @Test
  void shouldGenerateFibSequenceWithRecursiveMemoization() {
    Function<Integer, Program<Void, Void, Integer>> fib = memoizeRecursive((self, n) -> n < 2
        ? success(1)
        : zip(self.apply(n - 2), self.apply(n - 1), Integer::sum));

    assertThat(fib.apply(0).evalOrElseThrow()).isEqualTo(1);
    assertThat(fib.apply(1).evalOrElseThrow()).isEqualTo(1);
    assertThat(fib.apply(10).evalOrElseThrow()).isEqualTo(89);
    assertThat(fib.apply(22).evalOrElseThrow()).isEqualTo(28657);
  }

  @Test
  void shouldGenerateBigFibSequenceWithRecursiveMemoization() {
    Function<BigInteger, Program<Void, Void, BigInteger>> fib = memoizeRecursive((self, n) ->
        n.compareTo(BigInteger.TWO) < 0
            ? success(BigInteger.ONE)
            : zip(self.apply(n.subtract(BigInteger.TWO)), self.apply(n.subtract(BigInteger.ONE)), BigInteger::add));

    assertThat(fib.apply(BigInteger.valueOf(9999)).evalOrElseThrow().toString())
      .hasSize(2090);
  }

  @Test
  void testUnsafe() {
    assertThatThrownBy(() -> unsafeSum(100000, 0)).isInstanceOf(StackOverflowError.class);
  }

  @Test
  void shouldSleep() {
    var duration = Delay.ofSeconds(2);

    var result = sleep(duration).timed().evalOrElseThrow();

    assertThat(result.duration())
      .isCloseTo(duration.toDuration(), Duration.ofMillis(100));
  }

  @Test
  void sleepWithAZeroDoesNotWait() {
    assertThat(sleep(Delay.ZERO).eval()).isEqualTo(Result.unit());
  }

  @Test
  void sleepTooLongForNanosecondsNeverExpires() {
    var program = sleep(Delay.MAX).timeout(Delay.ofMillis(100));

    assertThatThrownBy(program::eval).isInstanceOf(TimeoutException.class);
  }

  @Test
  void shouldDelay() throws Exception {
    var duration = Delay.ofSeconds(2);

    var result = clock.run(delayed(duration, () -> 10).timed()).getOrElseThrow();

    assertThat(result.duration())
      .isEqualTo(Duration.ofSeconds(2));
    assertThat(result.value())
      .isEqualTo(10);
  }

  @Test
  void shouldTimeoutOnASingleThreadExecutor() throws Exception {
    // the sleep of the timeout used to complete on the executor, queued behind the thread that
    // waits for it
    var executor = Executors.newSingleThreadExecutor();
    try {
      var program = never().timeout(Delay.ofMillis(100), executor);

      var future = program.fork().evalOrElseThrow().future();

      // the program fails with a timeout; a deadlock would make get itself throw a bare TimeoutException
      assertThatThrownBy(() -> future.get(5, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(TimeoutException.class);
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void shouldTimeout() throws Exception {
    var p1 = delayed(Delay.ofSeconds(20), () -> 10);
    var p2 = p1.timeout(Delay.ofSeconds(1));

    var future = clock.evalAsync(p2);
    clock.advance(Delay.ofSeconds(1));

    assertThatThrownBy(future::get)
      .hasCauseInstanceOf(TimeoutException.class);
  }

  @Test
  void timeoutReturnsTheResultOfAProgramThatFinishesWhileBeingCancelled() {
    var program = delayed(Delay.ofMillis(300), () -> "done")
        .uncancelable()
        .timeout(Delay.ofMillis(50));

    // the cancellation arrives while it runs and has no step left to stop it: its result is not lost
    assertThat(program.evalOrElseThrow()).isEqualTo("done");
  }

  @Test
  void timeoutFailFailsWithTheErrorOnceTheProgramHasStopped() {
    var released = new AtomicBoolean();
    Program<Void, String, Integer> program = Program.<Void, String, Integer>never()
        .ensuring(task(() -> released.set(true)))
        // the program has started once the delay of the timeout expires
        .timeoutFail(Delay.ofMillis(100), () -> "timeout");

    assertThat(program.eval()).isEqualTo(Result.failure("timeout"));
    assertThat(released).isTrue();
  }

  @Test
  void timeoutFailCanBeRetried() {
    var attempts = new AtomicInteger();
    Program<Void, String, Integer> program = Program.<Void, String, Integer>suspend(
            () -> attempts.incrementAndGet() < 3 ? never() : success(10))
        .timeoutFail(Delay.ofMillis(200), () -> "timeout")
        .retry(3);

    assertThat(program.eval()).isEqualTo(Result.success(10));
    assertThat(attempts).hasValue(3);
  }

  @Test
  void timeoutFailKeepsTheResultOfTheProgram() {
    var errors = new AtomicInteger();
    Supplier<String> error = () -> "timeout " + errors.incrementAndGet();

    assertThat(Program.<Void, String, Integer>success(10).timeoutFail(Delay.ofSeconds(10), error).eval())
        .isEqualTo(Result.success(10));
    assertThat(Program.<Void, String, Integer>failure("error").timeoutFail(Delay.ofSeconds(10), error).eval())
        .isEqualTo(Result.failure("error"));
    assertThat(errors).hasValue(0);
  }

  @Test
  void timeoutFailDoesNotReplaceATimeoutExceptionOfTheProgram() {
    Program<Void, String, Integer> program = Program.<Void, String, Integer>never()
        .timeout(Delay.ofMillis(50))
        .timeoutFail(Delay.ofSeconds(10), () -> "timeout");

    assertThatThrownBy(program::eval).isInstanceOf(TimeoutException.class);
  }

  @Test
  void timeoutFailWithoutDelayDoesNotRunTheProgram() {
    var executed = new AtomicBoolean();
    Program<Void, String, Unit> program = Program.<Void, String>task(() -> executed.set(true))
        .timeoutFail(Delay.ZERO, () -> "timeout");

    assertThat(program.eval()).isEqualTo(Result.failure("timeout"));
    assertThat(executed).isFalse();
  }

  @Test
  void timeoutFailWithMaxDelayReturnsTheSameProgram() {
    Program<Void, String, Integer> program = success(10);

    assertThat(program.timeoutFail(Delay.MAX, () -> "timeout")).isSameAs(program);
  }

  @Test
  void shouldNotTimeout() throws Exception {
    var p1 = delayed(Delay.ofSeconds(2), () -> 10);
    var p2 = p1.timeout(Delay.ofSeconds(10));

    var result = clock.run(p2).getOrElseThrow();

    assertThat(result).isEqualTo(10);
  }

  @Test
  void shouldFailBeforeTimeout() throws Exception {
    var p1 = sleep(Delay.ofSeconds(1)).andThen(failure("error"));
    var p2 = p1.timeout(Delay.ofSeconds(10));

    var result = clock.run(p2.timedResult()).getOrElseThrow();

    assertThat(result.duration())
      .isEqualTo(Duration.ofSeconds(1));
    assertThat(result.value())
      .isEqualTo(Result.failure("error"));
  }

  @Test
  void shouldRaiseException() {
    var program = raise(UnsupportedOperationException::new);

    assertThatThrownBy(() -> program.evalOrElseThrow())
      .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void shouldCatchException() {
    var program = raise(UnsupportedOperationException::new)
        .catchAll(_ -> success(10));

    var result = program.evalOrElseThrow();

    assertThat(result).isEqualTo(10);
  }

  @Test
  void shouldCatchExceptionFromTask() {
    var program = task(() -> {
        throw new UnsupportedOperationException();
      }).catchAll(_ -> unit());

    var result = program.evalOrElseThrow();

    assertThat(result).isEqualTo(Unit.unit());
  }

  @Test
  void shouldFailWhenProgramIsNull() {
    var program = success(1).flatMap(_ -> null);

    assertThatThrownBy(() -> program.eval())
        .isInstanceOf(NullPointerException.class)
        .hasMessage("program cannot be null");
  }

  @Test
  void shouldRecoverWhenProgramIsNull() {
    var program = suspend(() -> null)
        .catchAll(_ -> success(-1));

    var result = program.eval();

    assertThat(result).isEqualTo(Result.success(-1));
  }

  @Test
  void shouldNotCatchExceptionOutsideCatchScope() {
    var program = success(1)
        .catchAll(_ -> success(-1))
        .map(_ -> {
          throw new UnsupportedOperationException();
        });

    assertThatThrownBy(program::evalOrElseThrow).isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void shouldDiscardContinuationsInsideCatchScope() {
    var program = raise(UnsupportedOperationException::new)
        .map(x -> "mapped:" + x)
        .catchAll(_ -> success("recovered"));

    var result = program.evalOrElseThrow();

    assertThat(result).isEqualTo("recovered");
  }

  @Test
  void shouldPropagateExceptionFromHandlerToOuterCatch() {
    var program = raise(UnsupportedOperationException::new)
        .catchAll(_ -> raise(IllegalStateException::new))
        .catchAll(e -> success(e.getClass().getSimpleName()));

    var result = program.evalOrElseThrow();

    assertThat(result).isEqualTo("IllegalStateException");
  }

  @Test
  void shouldValidate() {
    var validator = Program.<Void, String, Tuple<Integer, String>>validator(
        Validator.ofField(Tuple::a, Objects::nonNull, _ -> "cannot be null"),
        Validator.ofField(Tuple::b, not(String::isEmpty), _ -> "cannot be empty"));

    var result1 = validator.apply(new Tuple<>(1, "hola")).eval();
    var result2 = validator.apply(new Tuple<>(1, "")).eval();
    var result3 = validator.apply(new Tuple<>(null, "hola")).eval();
    var result4 = validator.apply(new Tuple<>(null, "")).eval();

    assertThat(result1).isEqualTo(Result.success(new Tuple<>(1, "hola")));
    assertThat(result2).isEqualTo(Result.failure(List.of("cannot be empty")));
    assertThat(result3).isEqualTo(Result.failure(List.of("cannot be null")));
    assertThat(result4).isEqualTo(Result.failure(List.of("cannot be null", "cannot be empty")));
  }

  @Test
  void shouldReleaseResource(@Mock AutoCloseable resource) throws Exception {
    var program = bracket(() -> resource, Program::success);

    var result = program.evalOrElseThrow();

    assertThat(result).isEqualTo(resource);
    verify(resource).close();
  }

  @Test
  void shouldReleaseResourceUsingProgram(@Mock AutoCloseable resource) throws Exception {
    var program = bracket(supply(() -> resource), Program::success);

    var result = program.evalOrElseThrow();

    assertThat(result).isEqualTo(resource);
    verify(resource).close();
  }

  @Test
  void shouldReleaseResourceOnFailure(@Mock AutoCloseable resource) throws Exception {
    var program = bracket(() -> resource, _ -> failure(new UnsupportedOperationException()));

    var result = program.eval();

    assertThat(result).isInstanceOf(Result.Failure.class);
    verify(resource).close();
  }

  @Test
  void shouldReleaseResourceOnException(@Mock AutoCloseable resource) throws Exception {
    var program = bracket(() -> resource, _ -> raise(UnsupportedOperationException::new));

    assertThrows(UnsupportedOperationException.class, program::eval);

    verify(resource).close();
  }

  @Test
  void bracketThrowsTheCheckedExceptionOfCloseAsItIs() {
    var exception = new IOException("close");
    AutoCloseable resource = () -> {
      throw exception;
    };
    var program = bracket(supply(() -> resource), _ -> success("used"));

    assertThatThrownBy(program::eval).isSameAs(exception);
  }

  @Test
  void bracketCaseReleasesWithSucceeded() {
    var seen = new AtomicReference<Outcome<?, ?>>();
    var program = bracketCase(
        Program.<Void, String, String>success("resource"),
        r -> success(r + " used"),
        (_, o) -> record(seen, o));

    assertThat(program.eval()).isEqualTo(Result.success("resource used"));
    assertThat(seen.get()).isEqualTo(Outcome.succeeded("resource used"));
  }

  @Test
  void bracketCaseReleasesWithFailed() {
    var seen = new AtomicReference<Outcome<?, ?>>();
    var program = bracketCase(
        Program.<Void, String, String>success("resource"),
        _ -> failure("boom"),
        (_, o) -> record(seen, o));

    assertThat(program.eval()).isEqualTo(Result.failure("boom"));
    assertThat(seen.get()).isEqualTo(Outcome.failed("boom"));
  }

  @Test
  void bracketCaseReleasesWithErrored() {
    var seen = new AtomicReference<Outcome<?, ?>>();
    var error = new IllegalStateException();
    var program = bracketCase(
        Program.<Void, String, String>success("resource"),
        _ -> raise(() -> error),
        (_, o) -> record(seen, o));

    assertThatThrownBy(program::eval).isSameAs(error);
    assertThat(seen.get()).isEqualTo(Outcome.errored(error));
  }

  @Test
  void bracketCaseReleasesWithCanceledWhenTheUseIsCancelled() {
    var seen = new AtomicReference<Outcome<?, ?>>();
    var released = new AtomicReference<String>();
    var started = new CompletableFuture<Void>();
    var fiber = bracketCase(
        Program.<Void, String, String>success("resource"),
        _ -> Program.<Void, String>task(() -> started.complete(null)).andThen(never()),
        (r, o) -> record(seen, o).andThen(Program.<Void, Void>task(() -> released.set(r))))
        .fork()
        .evalOrElseThrow();
    started.join();

    fiber.<Void, Void>cancel().evalOrElseThrow();

    assertThat(seen.get()).isEqualTo(Outcome.canceled());
    assertThat(released.get()).isEqualTo("resource");
  }

  @Test
  void bracketCaseDoesNotReleaseWhenTheAcquisitionFails() {
    var seen = new AtomicReference<Outcome<?, ?>>();
    var program = bracketCase(
        Program.<Void, String, String>failure("no resource"),
        r -> success(r + " used"),
        (_, o) -> record(seen, o));

    assertThat(program.eval()).isEqualTo(Result.failure("no resource"));
    assertThat(seen.get()).isNull();
  }

  @Test
  void bracketCaseReleaseThatThrowsReplacesTheValue() {
    var program = bracketCase(
        Program.<Void, String, String>success("resource"),
        r -> success(r + " used"),
        (_, _) -> raise(() -> new IllegalStateException("release")));

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("release");
  }

  @Test
  void bracketCaseReleaseThatThrowsAfterAnExceptionIsSuppressed() {
    var program = bracketCase(
        Program.<Void, String, String>success("resource"),
        _ -> raise(() -> new IllegalArgumentException("use")),
        (_, _) -> raise(() -> new IllegalStateException("release")));

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("use")
        .satisfies(e -> assertThat(e.getSuppressed())
            .extracting(Throwable::getMessage)
            .containsExactly("release"));
  }

  @Test
  void theExceptionsOfChainedFinalizersAreSuppressedInTheFirstOne() {
    var program = raise(() -> new IllegalArgumentException("program"))
        .ensuring(raise(() -> new IllegalStateException("first")))
        .ensuring(raise(() -> new IllegalStateException("second")));

    // like try-with-resources: the exception of the program goes on, and the ones of the
    // finalizers are added to it as suppressed, in the order they ran
    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("program")
        .satisfies(e -> assertThat(e.getSuppressed())
            .extracting(Throwable::getMessage)
            .containsExactly("first", "second"));
  }

  @Test
  void onExitSeesSucceededAndKeepsTheValue() {
    var seen = new AtomicReference<Outcome<String, String>>();
    var program = Program.<Void, String, String>success("a").onExit(o -> record(seen, o));

    assertThat(program.eval()).isEqualTo(Result.success("a"));
    assertThat(seen.get()).isEqualTo(Outcome.succeeded("a"));
  }

  @Test
  void onExitSeesFailedAndKeepsTheError() {
    var seen = new AtomicReference<Outcome<String, String>>();
    var program = Program.<Void, String, String>failure("boom").onExit(o -> record(seen, o));

    assertThat(program.eval()).isEqualTo(Result.failure("boom"));
    assertThat(seen.get()).isEqualTo(Outcome.failed("boom"));
  }

  @Test
  void onExitSeesErroredAndKeepsTheException() {
    var seen = new AtomicReference<Outcome<String, String>>();
    var error = new IllegalStateException();
    var program = Program.<Void, String, String>raise(() -> error).onExit(o -> record(seen, o));

    assertThatThrownBy(program::eval).isSameAs(error);
    assertThat(seen.get()).isEqualTo(Outcome.errored(error));
  }

  @Test
  void onExitSeesCanceledWhenTheProgramIsCancelled() {
    var seen = new AtomicReference<Outcome<String, Unit>>();
    var started = new CompletableFuture<Void>();
    var fiber = Program.<Void, String>task(() -> started.complete(null))
        .andThen(Program.<Void, String, Unit>never())
        .onExit(o -> record(seen, o))
        .fork()
        .evalOrElseThrow();
    started.join();

    fiber.<Void, Void>cancel().evalOrElseThrow();

    assertThat(seen.get()).isEqualTo(Outcome.canceled());
  }

  @Test
  void onExitSeesTheCancellationOfAJoinedFiberAsErrored() {
    // the program that joins isn't cancelled: the cancellation of the fiber is an ordinary exception
    var seen = new AtomicReference<Outcome<String, Unit>>();
    var program = pipe(
        Program.<Void, String, Unit>never().fork(),
        inner -> inner.<Void, String>cancel().andThen(inner.join()))
        .onExit(o -> record(seen, o));

    assertThatThrownBy(program::eval).isInstanceOf(CancellationException.class);
    assertThat(seen.get()).isInstanceOfSatisfying(Outcome.Errored.class,
        errored -> assertThat(errored.exception()).isInstanceOf(CancellationException.class));
  }

  @Test
  void aFinalizerThatThrowsAfterASuccessReplacesTheValue() {
    var program = Program.<Void, String, String>success("a")
        .onExit(_ -> raise(() -> new IllegalStateException("finalizer")));

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("finalizer");
  }

  @Test
  void aFinalizerThatThrowsAfterAnExceptionIsSuppressed() {
    var program = Program.<Void, String, String>raise(() -> new IllegalArgumentException("program"))
        .onExit(_ -> raise(() -> new IllegalStateException("finalizer")));

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("program")
        .satisfies(e -> assertThat(e.getSuppressed())
            .extracting(Throwable::getMessage)
            .containsExactly("finalizer"));
  }

  @Test
  void aFunctionThatThrowsAfterASuccessIsLikeAThrowingFinalizer() {
    var program = Program.<Void, String, String>success("a")
        .onExit(_ -> {
          throw new IllegalStateException("function");
        });

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("function");
  }

  @Test
  void aFunctionThatThrowsAfterAnExceptionIsSuppressed() {
    var program = Program.<Void, String, String>raise(() -> new IllegalArgumentException("program"))
        .onExit(_ -> {
          throw new IllegalStateException("function");
        });

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("program")
        .satisfies(e -> assertThat(e.getSuppressed())
            .extracting(Throwable::getMessage)
            .containsExactly("function"));
  }

  @Test
  void shouldRecoverFromError(@Mock TestDsl.Service service) {
    when(service.operation())
      .thenReturn(Result.failure(newUnknownError()));

    var program = recover(newOperation(), _ -> success(1));

    var result = program.eval(service);

    assertThat(result).isEqualTo(Result.success(1));
  }

  @Test
  void shouldInterruptAnInterruptibleTask() throws InterruptedException {
    var started = new CountDownLatch(1);
    var interrupted = new CountDownLatch(1);
    var executor = Executors.newSingleThreadExecutor();
    try {
      var result = interruptibleTask(executor, () -> {
        started.countDown();
        try {
          Thread.sleep(Long.MAX_VALUE);
        } catch (InterruptedException e) {
          interrupted.countDown();
        }
      }).fork().evalOrElseThrow().future();

      assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
      result.cancel(true);

      assertThat(interrupted.await(5, TimeUnit.SECONDS)).isTrue();
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void finalizersRunAfterTheInterruptedTaskStops() throws Exception {
    var started = new CountDownLatch(1);
    var stopped = new AtomicBoolean();
    var stoppedWhenReleased = new CompletableFuture<Boolean>();
    var executor = Executors.newSingleThreadExecutor();

    try {
      var future = interruptibleTask(executor, () -> {
          started.countDown();
          try {
            Thread.sleep(Long.MAX_VALUE);
          } catch (InterruptedException e) {
            // simulate cleanup that takes a while before the action returns
            try {
              Thread.sleep(200);
            } catch (InterruptedException _) {
            }
            stopped.set(true);
          }
        })
        .ensuring(task(() -> stoppedWhenReleased.complete(stopped.get())))
        .fork()
        .evalOrElseThrow().future();

      assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
      future.cancel(true);

      assertThat(stoppedWhenReleased.get(5, TimeUnit.SECONDS)).isTrue();
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void finalizersRunAfterTheInterruptedTaskStopsWithForkJoinPool() throws Exception {
    var started = new CountDownLatch(1);
    var stopped = new AtomicBoolean();
    var stoppedWhenReleased = new CompletableFuture<Boolean>();

    var future = interruptibleTask(() -> {
        started.countDown();
        try {
          Thread.sleep(Long.MAX_VALUE);
        } catch (InterruptedException e) {
          // simulate cleanup that takes a while before the action returns
          try {
            Thread.sleep(200);
          } catch (InterruptedException _) {
          }
          stopped.set(true);
        }
      })
      .ensuring(task(() -> stoppedWhenReleased.complete(stopped.get())))
      .fork()
      .evalOrElseThrow().future();

    assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
    future.cancel(true);

    assertThat(stoppedWhenReleased.get(5, TimeUnit.SECONDS)).isTrue();
  }

  @Test
  void taskReturnsUnitAndExecutesActionOnce() {
    var calls = new AtomicInteger();

    var result = task(calls::incrementAndGet)
        .evalOrElseThrow();

    assertThat(result).isEqualTo(Unit.unit());
    assertThat(calls).hasValue(1);
  }

  @Test
  void accessFutureCatchesError() {
    var program = Program.accessFuture(
        _ -> CompletableFuture.completedFuture(null));

    assertThatThrownBy(() -> program.eval()).isInstanceOf(NullPointerException.class);
  }

  @Test
  void accessFutureResultCatchesError() {
    var program = Program.accessFutureResult(
        _ -> CompletableFuture.completedFuture(null));

    assertThatThrownBy(() -> program.eval()).isInstanceOf(NullPointerException.class);
  }

  @Test
  void tapRunsTheEffectAndKeepsTheValue() {
    var calls = new AtomicInteger();

    var result = Program.success(1)
        .tap(_ -> task(calls::incrementAndGet))
        .eval();

    assertThat(result).isEqualTo(Result.success(1));
    assertThat(calls).hasValue(1);
  }

  @Test
  void tapDoesNotRunOnFailure() {
    var calls = new AtomicInteger();

    var result = Program.failure("boom")
        .tap(_ -> task(calls::incrementAndGet))
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(calls).hasValue(0);
  }

  @Test
  void tapErrorRunsTheEffectAndKeepsTheError() {
    var calls = new AtomicInteger();

    var result = Program.failure("boom")
        .tapError(_ -> task(calls::incrementAndGet))
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(calls).hasValue(1);
  }

  @Test
  void tapFailureReplacesTheResult() {
    var result = Program.success(1)
        .tap(_ -> failure("tap failed"))
        .eval();

    assertThat(result).isEqualTo(Result.failure("tap failed"));
  }

  @Test
  void peekWithAProgramNeverRunsIt() {
    // documents the trap: the program returned by the lambda is discarded
    var calls = new AtomicInteger();

    Program.success(1)
        .peek(_ -> task(calls::incrementAndGet))
        .eval();

    assertThat(calls).hasValue(0);
  }

  @Test
  void concurrentEvaluationsRunTheEffectOnce() {
    var calls = new AtomicInteger();
    var program =
        delayed(Delay.ofMillis(100), supply(calls::incrementAndGet))
            .memoized();
    var evaluations =
        IntStream.range(0, 50).mapToObj(_ -> program).toList();

    var result = Concurrent.parSequence(evaluations).evalOrElseThrow();

    assertThat(result).hasSize(50).containsOnly(1);
    assertThat(calls).hasValue(1);
  }

  @Test
  void aTypedFailureIsCachedAndSharedToo() {
    var calls = new AtomicInteger();
    var program =
        Program.suspend(() -> {
          calls.incrementAndGet();
          return failure("boom");
        }).memoized();

    assertThat(program.eval()).isEqualTo(Result.failure("boom"));
    assertThat(program.eval()).isEqualTo(Result.failure("boom"));
    assertThat(calls).hasValue(1);
  }

  @Test
  void anExceptionIsNotCachedAndAWaiterRunsItAgain() {
    var attempts = new AtomicInteger();
    var flaky = delayed(Delay.ofMillis(50), suspend(() ->
            attempts.incrementAndGet() == 1
                ? raise(IllegalStateException::new)
                : success(42)))
            .memoized();
    var safe = flaky.catchAll(_ -> success(-1));

    // one evaluation leads and fails, the other waits, retries and gets 42
    var result = Concurrent.parSequence(safe, flaky.catchAll(_ -> success(-1))).evalOrElseThrow();

    assertThat(result).containsExactlyInAnyOrder(-1, 42);
    assertThat(attempts).hasValue(2);
  }

  @Test
  void aCancelledWaiterDoesNotAffectTheOthers() throws InterruptedException {
    var calls = new AtomicInteger();
    var started = new CountDownLatch(1);
    var release = new CompletableFuture<Void>();
    var program = Program.<Void, Void, Integer>supply(() -> {
      calls.incrementAndGet();
      started.countDown();
      release.join();
      return 42;
    }).memoized();

    var leader = program.fork().evalOrElseThrow();
    started.await();
    var waiter = program.fork().evalOrElseThrow();
    // gives the waiter time to start waiting for the leader
    Thread.sleep(50);
    waiter.cancel().evalOrElseThrow();
    release.complete(null);

    assertThat(waiter.poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(leader.join().evalOrElseThrow()).isEqualTo(42);
    assertThat(program.evalOrElseThrow()).isEqualTo(42);
    assertThat(calls).hasValue(1);
  }

  @Test
  void aCancelledLeaderLetsAWaiterRunItAgain() throws InterruptedException {
    var attempts = new AtomicInteger();
    var started = new CountDownLatch(1);
    var program = Program.<Void, Void, Integer>suspend(() -> {
      if (attempts.incrementAndGet() == 1) {
        started.countDown();
        return never();
      }
      return success(42);
    }).memoized();

    var leader = program.fork().evalOrElseThrow();
    started.await();
    var waiter = program.fork().evalOrElseThrow();
    // gives the waiter time to start waiting for the leader
    Thread.sleep(50);
    leader.cancel().evalOrElseThrow();

    assertThat(waiter.join().evalOrElseThrow()).isEqualTo(42);
    assertThat(program.evalOrElseThrow()).isEqualTo(42);
    assertThat(attempts).hasValue(2);
  }

  @Test
  void discardPreservesFailure() {
    var result = Program.failure("error")
        .discard()
        .eval();

    assertThat(result).isEqualTo(Result.failure("error"));
  }

  @Test
  void discardReplacesSuccessWithUnit() {
    var result = Program.success(1)
        .discard()
        .eval();

    assertThat(result).isEqualTo(Result.unit());
  }

  @Test
  void aLongChainOfMapsIsStackSafe() {
    Program<Void, String, Integer> program = success(0);
    for (int i = 0; i < 100_000; i++) {
      program = program.map(x -> x + 1).mapError(e -> e);
    }

    assertThat(program.eval()).isEqualTo(Result.success(100_000));
  }

  @Test
  void anExceptionOfAMapperCanBeCaught() {
    var program = Program.<Void, String, Integer>success(1)
        .<Integer>map(_ -> {
          throw new IllegalStateException();
        })
        .catchAll(_ -> success(-1));

    assertThat(program.eval()).isEqualTo(Result.success(-1));
  }

  @Test
  void mapDoesNotTransformAnException() {
    var mapped = new AtomicInteger();
    var program = Program.<Void, String, Integer>raise(IllegalStateException::new)
        .map(x -> mapped.incrementAndGet() + x)
        .mapError(e -> e + "!");

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(mapped).hasValue(0);
  }

  @Test
  void aFinalizerBetweenTwoMapsSeesTheValueOfTheFirstOne() {
    var seen = new AtomicReference<Outcome<?, ?>>();
    var program = Program.<Void, String, Integer>success(1)
        .map(x -> x + 1)
        .onExit(o -> record(seen, o))
        .map(x -> x * 10);

    assertThat(program.eval()).isEqualTo(Result.success(20));
    assertThat(seen.get()).isEqualTo(Outcome.succeeded(2));
  }

  @Test
  void aFailureGoesThroughFlatMapsWithoutRunningThem() {
    var called = new AtomicInteger();
    var program = Program.<Void, String, Integer>failure("boom")
        .flatMap(x -> success(called.incrementAndGet() + x))
        .flatMap(x -> success(called.incrementAndGet() + x));

    assertThat(program.eval()).isEqualTo(Result.failure("boom"));
    assertThat(called).hasValue(0);
  }

  @Test
  void aSuccessGoesThroughFlatMapErrorsWithoutRunningThem() {
    var called = new AtomicInteger();
    var program = Program.<Void, String, Integer>success(1)
        .flatMapError(e -> failure(called.incrementAndGet() + e))
        .flatMapError(e -> failure(called.incrementAndGet() + e));

    assertThat(program.eval()).isEqualTo(Result.success(1));
    assertThat(called).hasValue(0);
  }

  @Test
  void aFailureThroughALongChainOfFlatMapsIsStackSafe() {
    Program<Void, String, Integer> program = failure("boom");
    for (int i = 0; i < 100_000; i++) {
      program = program.flatMap(x -> success(x + 1));
    }

    assertThat(program.eval()).isEqualTo(Result.failure("boom"));
  }

  @Test
  void aSuccessThroughALongChainOfFlatMapErrorsIsStackSafe() {
    Program<Void, String, Integer> program = success(1);
    for (int i = 0; i < 100_000; i++) {
      program = program.flatMapError(e -> failure(e + "!"));
    }

    assertThat(program.eval()).isEqualTo(Result.success(1));
  }

  @Test
  void successWithUnitReturnsUnitProgram() {
    assertThat(Program.success(Unit.unit()))
        .isSameAs(Program.unit());
  }

  @Test
  void localTransformsTheEnvironment() {
    Program<Integer, Void, Integer> program =
        Combine.local(
            Program.access(String::length),
            length -> "x".repeat(length));

    assertThat(program.eval(3)).isEqualTo(Result.success(3));
  }

  @Test
  void localRestoresTheOriginalEnvironment() {
    Program<String, Void, String> program = Combine.pipe(
        Program.access(String::toUpperCase),
        upper -> Combine.pipe(
          Combine.local(
            Program.access(String::valueOf),
            String::length),
          length -> Combine.chain(
            Program.access(String::toLowerCase),
            lower -> upper + ":" + length + ":" + lower)));

    assertThat(program.eval("Diesel"))
        .isEqualTo(Result.success("DIESEL:6:diesel"));
  }

  @Test
  void nestedLocalScopesRestoreTheirPreviousEnvironments() {
    Program<String, Void, String> program = Combine.pipe(
        Program.access(String::toUpperCase),
        upper ->
            Combine.pipe(
                Combine.local(
                    Combine.pipe(
                        Program.access(i -> "number:" + i),
                        inner ->
                            Combine.pipe(
                                Program.access(Object::toString),
                                number ->
                                    Combine.chain(
                                        Combine.local(
                                            Program.access(b -> b ? "true" : "false"),
                                            value -> value > 5),
                                        nested -> inner + ":" + number + ":" + nested
                                    )
                            )
                    ),
                    String::length),
                inner ->
                    Combine.chain(
                        Program.access(String::toLowerCase),
                        lower -> upper + ":" + inner + ":" + lower)
            )
        );

    assertThat(program.eval("diesel"))
        .isEqualTo(Result.success("DIESEL:number:6:6:true:diesel"));
  }

  @Test
  void provideSuppliesTheEnvironment() {
    Program<Void, Void, String> program =
        Combine.provide(
            Program.access(String::toUpperCase),
            "diesel");

    assertThat(program.eval())
        .isEqualTo(Result.success("DIESEL"));
  }

  @Test
  void provideDoesNotEvaluateTheProgramWhenCreated() {
    var calls = new AtomicInteger();

    Program<Void, Void, Unit> program =
        Combine.provide(
            Program.task(calls::incrementAndGet), "diesel");

    assertThat(calls).hasValue(0);

    var result = program.eval();

    assertThat(calls).hasValue(1);
    assertThat(result).isEqualTo(Result.unit());
  }

  @Test
  void localPreservesTypedFailures() {
    var program = Combine.local(
        Program.failure("boom"),
        String::valueOf);

    assertThat(program.eval(42))
        .isEqualTo(Result.failure("boom"));
  }

  @Test
  void catchAllOutsideLocalRunsWithTheOriginalEnvironment() {
    Program<Integer, Void, Integer> program =
        Combine.catchAll(
            Combine.local(
                Program.raise(IllegalStateException::new),
                Object::toString),
            _ -> Program.access(identity()));

    assertThat(program.eval(42))
        .isEqualTo(Result.success(42));
  }

  @Test
  void localMapperExceptionCanBeCaughtOutsideLocal() {
    Program<Integer, Void, Integer> program =
        Combine.catchAll(
          Combine.local(
              Program.<String, Void, Integer>access(String::length),
              _ -> {
                throw new IllegalStateException("mapper");
              }),
          _ -> Program.access(identity()));

    assertThat(program.eval(42))
        .isEqualTo(Result.success(42));
  }

  @Test
  void finalizerInsideLocalUsesTheTransformedEnvironment() {
    var seen = new AtomicReference<Integer>();

    Program<Integer, Void, String> program =
        Combine.local(
            Combine.ensuring(
                Program.success("resource"),
                Combine.pipe(
                    Program.access(String::length),
                    length -> task(() -> seen.set(length)))),
            value -> "x".repeat(value));

    assertThat(program.eval(6))
        .isEqualTo(Result.success("resource"));

    assertThat(seen).hasValue(6);
  }

  @Test
  void asyncInsideLocalReceivesTheTransformedEnvironment() {
    var seen = new AtomicReference<Integer>();

    var program = Combine.local(
        Program.async((value, callback) -> {
          seen.set(value.length());
          callback.complete(Result.success(value.length()));
        }),
        String::valueOf);

    assertThat(program.eval(123))
        .isEqualTo(Result.success(3));

    assertThat(seen).hasValue(3);
  }

  @Test
  void forkInsideLocalInheritsTheTransformedEnvironment() {
    var program = Program.<String, Void, Integer>access(String::length)
        .local(String::valueOf)
        .fork()
        .flatMap(Fiber::join);

    assertThat(program.eval(123))
        .isEqualTo(Result.success(3));
  }

  @Test
  void aRecursionThroughLocalSeesEveryEnvironmentAndRestoresTheOriginal() {
    Program<Integer, Void, Tuple<Integer, Integer>> program =
        pipe(nestedLocal(1_000_000), inner ->
            pipe(Program.access(identity()), outer -> success(new Tuple<>(inner, outer))));

    assertThat(program.eval(0))
        .isEqualTo(Result.success(new Tuple<>(1_000_000, 0)));
  }

  // the next local is in the tail of the previous one, like a loop
  private static Program<Integer, Void, Integer> nestedLocal(int n) {
    return n == 0
        ? Program.access(identity())
        : Combine.local(pipe(unit(), _ -> nestedLocal(n - 1)), value -> value + 1);
  }

  @Test
  void aLongChainOfLocalScopesIsStackSafe() {
    Program<Integer, Void, Integer> program = Program.access(identity());

    for (int i = 0; i < 100_000; i++) {
      program = program.local(value -> value + 1);
    }

    assertThat(program.eval(0))
        .isEqualTo(Result.success(100_000));
  }

  @Test
  void localMapperIsEvaluatedWhenTheProgramRuns() {
    var calls = new AtomicInteger();

    Program<String, Void, Integer> program =
        Combine.local(
            Program.access(String::length),
            value -> {
              calls.incrementAndGet();
              return value;
            });

    assertThat(calls).hasValue(0);

    assertThat(program.eval("diesel"))
        .isEqualTo(Result.success(6));

    assertThat(calls).hasValue(1);
  }

  @Test
  void localMapperIsEvaluatedForEveryEvaluation() {
    var calls = new AtomicInteger();

    Program<String, Void, Integer> program =
        Combine.local(
            Program.access(String::length),
            value -> {
              calls.incrementAndGet();
              return value;
            });

    var result1 = program.eval("diesel");
    var result2 = program.eval("diesel");

    assertThat(calls).hasValue(2);
    assertThat(result1).isEqualTo(Result.success(6));
    assertThat(result2).isEqualTo(Result.success(6));
  }

  @Test
  void localRestoresTheEnvironmentWhenCancelled() throws Exception {
    var seen = new AtomicReference<Integer>();
    var started = new CountDownLatch(1);

    Program<Integer, Void, Unit> program =
        Combine.onExit(
            Combine.local(
                Program.async((_, _) -> started.countDown()),
                Object::toString),
            _ -> Program.inspect(seen::set));

    var fiber = program.fork().provide(42).evalOrElseThrow();

    assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

    fiber.cancel().evalOrElseThrow();

    assertThat(seen).hasValue(42);
  }

  @Test
  void shouldIgnoreFallbackWhenSuccess() {
    var program = Program.success(5).orElse(Program.success(1));

    assertThat(program.evalOrElseThrow()).isEqualTo(5);
  }

  @Test
  void shouldUseFallbackWhenFailure() {
    var program = Program.failure("error").orElse(Program.success(1));

    assertThat(program.evalOrElseThrow()).isEqualTo(1);
  }

  @Test
  void shouldNotUseFallbackWhenException() {
    var program = Program.raise(UnsupportedOperationException::new)
        .orElse(Program.success(1));

    assertThatThrownBy(program::evalOrElseThrow).isInstanceOf(UnsupportedOperationException.class);
  }

  record Tuple<A, B>(@Nullable A a, @Nullable B b) {}

  static Program<TestDsl.Service, TestDsl.TestError, Integer> newOperation() {
    return accessResult(TestDsl.Service::operation);
  }

  static UnknownError newUnknownError() {
    return new TestDsl.UnknownError();
  }

  interface TestDsl {

    sealed interface TestError {}
    record UnknownError() implements TestError {}

    interface Service {
      Result<TestError, Integer> operation();
    }
  }

  static int unsafeSum(int n, int sum) {
    if (n == 0) {
      return sum;
    }
    return unsafeSum(n - 1, n + sum);
  }

  static Program<Void, Void, Integer> safeSum(int n, int sum) {
    if (n == 0) {
      return success(sum);
    }
    return suspend(() -> safeSum(n - 1, n + sum));
  }

  @Test
  void evalOrElseThrowKeepsTheErrorInTheMessage() {
    Program<Void, String, Integer> program = failure("not found");

    assertThatThrownBy(program::evalOrElseThrow)
        .isInstanceOf(NoSuchElementException.class)
        .hasMessage("program failed with error: not found");
  }

  @Test
  void evalOrElseThrowThrowsTheErrorIfItIsAnException() {
    var error = new IOException("not found");
    Program<Void, IOException, Integer> program = failure(error);

    assertThatThrownBy(program::evalOrElseThrow).isSameAs(error);
  }

  static Program<Void, Void, Integer> fib(int n) {
    if (n == 0 || n == 1) {
      return success(1);
    }
    var fib2 = suspend(() -> fib(n - 2));
    var fib1 = suspend(() -> fib(n - 1));
    return zip(fib2, fib1, Integer::sum);
  }

  Function<BigInteger, Program<Void, Void, BigInteger>> fibMemoized = memoizeRecursive(
      (self, n) -> {
        if (n.equals(BigInteger.ZERO) || n.equals(BigInteger.ONE)) {
          return success(BigInteger.ONE);
        }
        var fib2 = self.apply(n.subtract(BigInteger.valueOf(2)));
        var fib1 = self.apply(n.subtract(BigInteger.ONE));
        return zip(fib2, fib1, BigInteger::add);
      });

  private static <O> Program<Void, Void, Unit> record(AtomicReference<? super O> seen, O outcome) {
    return task(() -> seen.set(outcome));
  }
}
