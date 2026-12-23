/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Concurrent.parZip;
import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.inspect;
import static com.github.tonivade.diesel.Program.never;
import static com.github.tonivade.diesel.Program.raise;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.supply;
import static com.github.tonivade.diesel.Program.suspend;
import static com.github.tonivade.diesel.Program.task;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tonivade.diesel.test.TestClock;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

// a regression in the cancellation tests would leave them waiting forever instead of failing
@Timeout(value = 10, unit = TimeUnit.SECONDS)
class ResourceTest {

  private final List<String> log = new CopyOnWriteArrayList<>();

  // ---------------------------------------------------------------------------------------------
  // use
  // ---------------------------------------------------------------------------------------------

  @Test
  void useAcquiresUsesAndReleases() {
    var result = resource("a").use(this::use).eval();

    assertThat(result).isEqualTo(Result.success("a"));
    assertThat(log).containsExactly("acquire a", "use a", "release a");
  }

  @Test
  void releasesWhenUseFails() {
    var result = resource("a").use(_ -> failure("boom")).eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void releasesWhenUseThrows() {
    var program = resource("a").use(_ -> raise(IllegalStateException::new));

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void doesNotReleaseWhenAcquireFails() {
    var result = Resource.<Void, String, String>eval(failure("boom"))
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).isEmpty();
  }

  @Test
  void closesAnAutoCloseable() {
    AutoCloseable closeable = () -> log.add("close");

    Resource.<Void, String, AutoCloseable>from(success(closeable))
        .use(_ -> task(() -> log.add("use")))
        .eval();

    assertThat(log).containsExactly("use", "close");
  }

  @Test
  void theCheckedExceptionOfCloseIsThrownAsItIs() {
    var exception = new IOException("close");
    AutoCloseable closeable = () -> {
      throw exception;
    };

    var program = Resource.<Void, String, AutoCloseable>from(success(closeable))
        .use(_ -> success("used"));

    assertThatThrownBy(program::eval).isSameAs(exception);
  }

  @Test
  void canBeUsedMoreThanOnce() {
    var resource = resource("a");

    resource.use(this::use).eval();
    resource.use(this::use).eval();

    assertThat(log).containsExactly(
        "acquire a", "use a", "release a",
        "acquire a", "use a", "release a");
  }

  @Test
  void releasesWhenUseIsCancelled() {
    var started = new CompletableFuture<Void>();
    var program = resource("a").use(_ -> {
      started.complete(null);
      return never();
    });

    var fiber = program.fork().evalOrElseThrow();
    started.join();

    fiber.cancel().evalOrElseThrow();
    assertThat(fiber.poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(log)
        .containsExactly("acquire a", "release a");
  }

  @Test
  void releasesAComposedResourceInReverseOrderWhenUseIsCancelled() {
    var started = new CompletableFuture<Void>();
    var program = resource("a").flatMap(_ -> resource("b")).use(_ -> {
      started.complete(null);
      return never();
    });

    var fiber = program.fork().evalOrElseThrow();
    started.join();

    fiber.cancel().evalOrElseThrow();
    assertThat(fiber.poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(log)
        .containsExactly("acquire a", "acquire b", "release b", "release a");
  }

  @Test
  void useForeverKeepsTheResourceUntilItIsCancelled() {
    var acquired = new CompletableFuture<Void>();
    var program = resource("a")
        .evalTap(_ -> task(() -> acquired.complete(null)))
        .useForever();

    var fiber = program.fork().evalOrElseThrow();
    acquired.join();

    fiber.cancel().evalOrElseThrow();
    assertThat(fiber.poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(log)
        .containsExactly("acquire a", "release a");
  }

  @Test
  void aLongChainBuiltInALoopIsStackSafe() {
    var resource = Resource.<Void, String, Integer>of(0);
    for (int i = 0; i < 50_000; i++) {
      resource = resource.map(x -> x + 1);
    }

    var result = resource.use(Program::success).eval();

    assertThat(result).isEqualTo(Result.success(50_000));
  }

  @Test
  void aLongLeftNestedFlatMapChainReleasesWithoutOverflowingTheStack() {
    var released = new AtomicInteger();
    var resource = Resource.<Void, String, Integer>of(0);
    for (int i = 0; i < 50_000; i++) {
      resource = resource.flatMap(x ->
          Resource.make(success(x + 1), _ -> task(released::incrementAndGet)));
    }

    var result = resource.use(Program::success).eval();

    assertThat(result).isEqualTo(Result.success(50_000));
    assertThat(released).hasValue(50_000);
  }

  @Test
  void aLongRightNestedFlatMapChainReleasesWithoutOverflowingTheStack() {
    var released = new AtomicInteger();

    assertThat(rightNested(50_000, released).use(Program::success).eval())
        .isEqualTo(Result.success(0));
    assertThat(released).hasValue(50_001);
  }

  @Test
  void aLongChainOfLocalReleasesWithoutOverflowingTheStack() {
    var released = new AtomicInteger();
    Resource<Integer, String, Integer> resource = Resource.make(
        Program.<Integer, String, Integer>access(x -> x),
        _ -> task(released::incrementAndGet));
    for (int i = 0; i < 50_000; i++) {
      resource = resource.local(x -> x + 1);
    }

    var result = resource.use(Program::success).eval(0);

    assertThat(result).isEqualTo(Result.success(50_000));
    assertThat(released).hasValue(1);
  }

  private static Resource<Void, String, Integer> rightNested(int n, AtomicInteger released) {
    var leaf = Resource.<Void, String, Integer>make(
        success(n), _ -> task(released::incrementAndGet));
    // the mapper runs lazily, during acquisition, so building this doesn't recurse
    return n == 0 ? leaf : leaf.flatMap(_ -> rightNested(n - 1, released));
  }

  // ---------------------------------------------------------------------------------------------
  // composition
  // ---------------------------------------------------------------------------------------------

  @Test
  void mapKeepsTheRelease() {
    var result = resource("a").map(String::toUpperCase).use(this::use).eval();

    assertThat(result).isEqualTo(Result.success("A"));
    assertThat(log).containsExactly("acquire a", "use A", "release a");
  }

  @Test
  void mapReleasesWhenTheMapperThrows() {
    var program = resource("a")
        .<String>map(_ -> {
          throw new IllegalStateException();
        })
        .use(this::use);

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  @SuppressWarnings("NullAway") // NullAway already rejects it at compile time, but not every caller uses it
  void mapRejectsANullAndReleases() {
    var program = resource("a")
        .<String>map(_ -> null)
        .use(this::use);

    assertThatThrownBy(program::eval).isInstanceOf(NullPointerException.class);
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void mapKeepsTheReleaseInAComposedResource() {
    var result = resource("a")
        .flatMap(a -> resource("b").map(b -> a + b))
        .map(String::toUpperCase)
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.success("AB"));
    assertThat(log).containsExactly("acquire a", "acquire b", "use AB", "release b", "release a");
  }

  @Test
  void evalMapRunsTheProgramAndKeepsTheRelease() {
    var result = resource("a")
        .evalMap(a -> pipe(task(() -> log.add("eval " + a)), _ -> success(a + a)))
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.success("aa"));
    assertThat(log).containsExactly("acquire a", "eval a", "use aa", "release a");
  }

  @Test
  void evalMapReleasesWhenTheProgramFails() {
    var result = resource("a")
        .<String>evalMap(_ -> failure("boom"))
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void evalMapReleasesWhenTheProgramThrows() {
    var program = resource("a")
        .<String>evalMap(_ -> raise(IllegalStateException::new))
        .use(this::use);

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void evalMapReleasesWhenTheMapperThrows() {
    var program = resource("a")
        .<String>evalMap(_ -> {
          throw new IllegalStateException();
        })
        .use(this::use);

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void evalTapKeepsTheValue() {
    var result = resource("a")
        .evalTap(a -> task(() -> log.add("tap " + a)))
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.success("a"));
    assertThat(log).containsExactly("acquire a", "tap a", "use a", "release a");
  }

  @Test
  void evalTapReleasesWhenTheProgramFails() {
    var result = resource("a")
        .evalTap(_ -> failure("boom"))
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void flatMapReleasesInReverseOrder() {
    var result = resource("a")
        .flatMap(a -> resource(a + "b"))
        .flatMap(b -> resource(b + "c"))
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.success("abc"));
    assertThat(log).containsExactly(
        "acquire a", "acquire ab", "acquire abc",
        "use abc",
        "release abc", "release ab", "release a");
  }

  @Test
  void flatMapReleasesTheFirstWhenTheSecondFails() {
    var result = resource("a")
        .flatMap(_ -> Resource.<Void, String, String>eval(failure("boom")))
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void flatMapReleasesTheFirstWhenTheSecondThrows() {
    var program = resource("a")
        .flatMap(_ -> Resource.<Void, String, String>eval(raise(IllegalStateException::new)))
        .use(this::use);

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void flatMapReleasesTheFirstWhenTheMapperThrows() {
    var program = resource("a")
        .<String>flatMap(_ -> {
          throw new IllegalStateException();
        })
        .use(this::use);

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void zipKeepsBothOpenWhileUsed() {
    var result = Combine.zip(resource("a"), resource("b"), String::concat)
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.success("ab"));
    assertThat(log).containsExactly("acquire a", "acquire b", "use ab", "release b", "release a");
  }

  // ---------------------------------------------------------------------------------------------
  // errors
  // ---------------------------------------------------------------------------------------------

  @Test
  void mapErrorKeepsTheRelease() {
    var result = resource("a")
        .flatMap(_ -> Resource.eval(failure("boom")))
        .mapError(String::length)
        .use(Program::success)
        .eval();

    assertThat(result).isEqualTo(Result.failure(4));
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void orElseAcquiresTheFirstOnlyOnce() {
    var result = resource("a").orElse(resource("b")).use(this::use).eval();

    assertThat(result).isEqualTo(Result.success("a"));
    assertThat(log).containsExactly("acquire a", "use a", "release a");
  }

  @Test
  void orElseFallsBackWhenTheFirstFails() {
    var result = Resource.<Void, String, String>eval(failure("boom"))
        .orElse(resource("b"))
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.success("b"));
    assertThat(log).containsExactly("acquire b", "use b", "release b");
  }

  @Test
  void foldMapReleasesTheFirstWhenTheMapperThrows() {
    var program = resource("a")
        .foldMap(
            _ -> resource("fallback"),
            _ -> {
              throw new IllegalStateException();
            })
        .use(this::use);

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void foldMapPropagatesAnExceptionOfTheErrorMapper() {
    var program = Resource.<Void, String, String>eval(failure("boom"))
        .foldMap(
            _ -> {
              throw new IllegalStateException();
            },
            this::resource)
        .use(this::use);

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(log).isEmpty();
  }

  @Test
  void flatMapErrorPropagatesAnExceptionOfTheMapper() {
    var program = Resource.<Void, String, String>eval(failure("boom"))
        .<String>flatMapError(_ -> {
          throw new IllegalStateException();
        })
        .use(this::use);

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(log).isEmpty();
  }

  @Test
  void eitherIsLeftWhenTheFirstSucceeds() {
    var result = resource("a").either(resource("b")).use(Program::success).eval();

    assertThat(result).isEqualTo(Result.success(Either.left("a")));
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void eitherIsRightWhenTheFirstFails() {
    var result = Resource.<Void, String, String>eval(failure("boom"))
        .either(resource("b"))
        .use(Program::success)
        .eval();

    assertThat(result).isEqualTo(Result.success(Either.right("b")));
    assertThat(log).containsExactly("acquire b", "release b");
  }

  @Test
  void eitherFailsWithTheErrorOfTheAlternativeWhenBothFail() {
    var result = Resource.<Void, String, String>eval(failure("first"))
        .either(Resource.<Void, String, String>eval(failure("second")))
        .use(Program::success)
        .eval();

    assertThat(result).isEqualTo(Result.failure("second"));
    assertThat(log).isEmpty();
  }

  @Test
  void retryAcquiresAgainAfterAFailure() {
    var attempts = new AtomicInteger();
    var flaky = Resource.<Void, String, String>from(
        suspend(() -> attempts.incrementAndGet() == 1
            ? failure("boom")
            : success("a")),
        a -> log.add("release " + a));

    var result = flaky.retry().use(this::use).eval();

    assertThat(result).isEqualTo(Result.success("a"));
    assertThat(attempts).hasValue(2);
    assertThat(log).containsExactly("use a", "release a");
  }

  @Test
  void retryReleasesTheFirstBeforeAcquiringAgain() {
    var attempts = new AtomicInteger();
    var flaky = Resource.<Void, String, String>from(
        suspend(() -> attempts.incrementAndGet() == 1
            ? failure("boom")
            : success("b")),
        b -> log.add("release " + b));

    var result = resource("a").flatMap(_ -> flaky).retry().use(this::use).eval();

    assertThat(result).isEqualTo(Result.success("b"));
    assertThat(attempts).hasValue(2);
    assertThat(log).containsExactly(
        "acquire a", "release a",
        "acquire a", "use b", "release b", "release a");
  }

  @Test
  void retryWithZeroRetriesDoesNotAcquireAgain() {
    var attempts = new AtomicInteger();
    var failing = Resource.<Void, String, String>eval(
        suspend(() -> {
          attempts.incrementAndGet();
          return failure("boom");
        }));

    var result = failing.retry(0).use(this::use).eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(attempts).hasValue(1);
    assertThat(log).isEmpty();
  }

  @Test
  void theDelayOfRetryCanBeCancelledAfterAComposedAcquisitionFails() {
    var attempted = new CompletableFuture<Void>();
    var failing = Resource.<Void, String, String>eval(suspend(() -> {
      attempted.complete(null);
      return failure("boom");
    }));
    var program = resource("a").flatMap(_ -> failing)
        .retry(1, Delay.ofHours(1))
        .use(this::use);

    var fiber = program.fork().evalOrElseThrow();
    attempted.join();

    fiber.<Void, Void>cancel().evalOrElseThrow();
    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    // the first resource was released before the delay started, and it's not acquired again
    assertThat(log).containsExactly("acquire a", "release a");
  }

  // ---------------------------------------------------------------------------------------------
  // make
  // ---------------------------------------------------------------------------------------------

  @Test
  void makeReleasesWithAProgram() {
    var result = Resource.<Void, String, String>make(
            success("a"),
            a -> task(() -> log.add("release " + a)))
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.success("a"));
    assertThat(log).containsExactly("use a", "release a");
  }

  @Test
  void makeAcquiresAndReleasesWithTheState() {
    var state = new CopyOnWriteArrayList<String>();

    var result = Resource.<List<String>, String, String>make(
            s -> {
              s.add("acquire a");
              return "a";
            },
            a -> inspect(s -> s.add("release " + a)))
        .use(Program::success)
        .eval(state);

    assertThat(result).isEqualTo(Result.success("a"));
    assertThat(state).containsExactly("acquire a", "release a");
  }

  @Test
  void theOuterIsReleasedEvenIfTheInnerReleaseThrows() {
    var inner = Resource.<Void, String, String>make(
        success("b"),
        _ -> raise(IllegalStateException::new));

    var program = resource("a").flatMap(_ -> inner).use(this::use);

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(log).containsExactly("acquire a", "use b", "release a");
  }

  @Test
  void theInnerReleaseExceptionWinsWhenBothReleasesThrow() {
    var outer = Resource.<Void, String, String>make(
        success("a"),
        _ -> raise(() -> new IllegalStateException("outer")));
    var inner = Resource.<Void, String, String>make(
        success("b"),
        _ -> raise(() -> new IllegalArgumentException("inner")));

    var program = outer.flatMap(_ -> inner).use(this::use);

    // like try-with-resources: the first exception wins and the next ones are suppressed
    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("inner")
        .satisfies(e -> assertThat(e.getSuppressed())
            .singleElement()
            .isInstanceOf(IllegalStateException.class)
            .extracting(Throwable::getMessage)
            .isEqualTo("outer"));
    assertThat(log).containsExactly("use b");
  }

  @Test
  void theReleaseExceptionsAreSuppressedInsideEachOther() {
    var outer = Resource.<Void, String, String>make(
        success("a"),
        _ -> raise(() -> new IllegalStateException("outer")));
    var inner = Resource.<Void, String, String>make(
        success("b"),
        _ -> raise(() -> new IllegalStateException("inner")));

    var program = outer.flatMap(_ -> inner)
        .use(_ -> raise(() -> new IllegalArgumentException("use")));

    // both releases are a single finalizer, so the exception of the outer release is suppressed
    // inside the one of the inner release, and that one inside the exception of use
    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("use")
        .satisfies(use -> assertThat(use.getSuppressed())
            .singleElement()
            .satisfies(release -> {
              assertThat(release).hasMessage("inner");
              assertThat(release.getSuppressed())
                  .singleElement()
                  .extracting(Throwable::getMessage)
                  .isEqualTo("outer");
            }));
  }

  @Test
  void theUseExceptionWinsWhenTheReleaseThrows() {
    var resource = Resource.<Void, String, String>make(
        success("a"),
        _ -> raise(() -> new IllegalStateException("release")));

    var program = resource.use(_ -> raise(() -> new IllegalArgumentException("use")));

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("use")
        .satisfies(e -> assertThat(e.getSuppressed())
            .singleElement()
            .isInstanceOf(IllegalStateException.class));
  }

  @Test
  void theNextAcquisitionExceptionWinsWhenThePreviousReleaseThrows() {
    var outer = Resource.<Void, String, String>make(
        success("a"),
        _ -> raise(() -> new IllegalStateException("release")));
    var inner = Resource.<Void, String, String>make(
        raise(() -> new IllegalArgumentException("acquire")),
        _ -> Program.unit());

    var program = outer.flatMap(_ -> inner).use(this::use);

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("acquire")
        .satisfies(e -> assertThat(e.getSuppressed())
            .singleElement()
            .isInstanceOf(IllegalStateException.class));
  }

  // ---------------------------------------------------------------------------------------------
  // cancellation during acquisition
  // ---------------------------------------------------------------------------------------------

  @Test
  void aCancelledAcquisitionFinishesAndIsReleasedWithoutUsingIt() {
    var acquiring = new CompletableFuture<Void>();
    var gate = new CompletableFuture<Void>();
    var program = Resource.<Void, String, String>from(
            supply(() -> blockUntilOpen(acquiring, gate, "a")),
            a -> log.add("release " + a))
        .use(this::use);

    var future = program.fork().evalOrElseThrow().future();
    acquiring.join();

    assertThat(future.cancel(true)).isTrue();
    gate.complete(null);

    assertThatThrownBy(future::join).isInstanceOf(CancellationException.class);
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void aCancelledComposedAcquisitionReleasesEveryResourceInReverseOrder() {
    var acquiring = new CompletableFuture<Void>();
    var gate = new CompletableFuture<Void>();
    var blocking = Resource.<Void, String, String>from(
        supply(() -> blockUntilOpen(acquiring, gate, "b")),
        b -> log.add("release " + b));

    var program = resource("a").flatMap(_ -> blocking).use(this::use);

    var future = program.fork().evalOrElseThrow().future();
    acquiring.join();

    assertThat(future.cancel(true)).isTrue();
    gate.complete(null);

    assertThatThrownBy(future::join).isInstanceOf(CancellationException.class);
    assertThat(log).containsExactly("acquire a", "acquire b", "release b", "release a");
  }

  // ---------------------------------------------------------------------------------------------
  // makeFull
  // ---------------------------------------------------------------------------------------------

  @Test
  void aPolledWaitInTheAcquisitionCanBeCancelled() {
    var waiting = new CompletableFuture<Void>();
    var program = waitingForever(waiting).use(this::use);

    var fiber = program.fork().evalOrElseThrow();
    waiting.join();

    fiber.<Void, Void>cancel().evalOrElseThrow();
    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(log).isEmpty(); // nothing was acquired, so nothing is released
  }

  @Test
  void aPolledWaitInTheNextAcquisitionCanBeCancelledAndReleasesThePrevious() {
    var waiting = new CompletableFuture<Void>();
    var program = resource("a").flatMap(_ -> waitingForever(waiting)).use(this::use);

    var fiber = program.fork().evalOrElseThrow();
    waiting.join();

    fiber.<Void, Void>cancel().evalOrElseThrow();
    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void aPolledWaitInTheFallbackOfFlatMapErrorCanBeCancelled() {
    var waiting = new CompletableFuture<Void>();
    var program = Resource.<Void, String, String>eval(failure("boom"))
        .flatMapError(_ -> waitingForever(waiting))
        .use(this::use);

    var fiber = program.fork().evalOrElseThrow();
    waiting.join();

    fiber.<Void, Void>cancel().evalOrElseThrow();
    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(log).isEmpty(); // neither the failed nor the fallback resource was acquired
  }

  @Test
  void aPolledWaitInTheAlternativeOfEitherCanBeCancelled() {
    var waiting = new CompletableFuture<Void>();
    var program = Resource.<Void, String, String>eval(failure("boom"))
        .either(waitingForever(waiting))
        .use(Program::success);

    var fiber = program.fork().evalOrElseThrow();
    waiting.join();

    fiber.<Void, Void>cancel().evalOrElseThrow();
    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(log).isEmpty(); // neither the failed nor the alternative resource was acquired
  }

  @Test
  void theDelayOfRetryCanBeCancelled() {
    var attempted = new CompletableFuture<Void>();
    var program = Resource.<Void, String, String>eval(suspend(() -> {
          attempted.complete(null);
          return failure("boom");
        }))
        .retry(1, Delay.ofHours(1))
        .use(this::use);

    var fiber = program.fork().evalOrElseThrow();
    attempted.join();

    fiber.<Void, Void>cancel().evalOrElseThrow();
    // it doesn't wait for the hour of the delay
    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(log).isEmpty();
  }

  // ---------------------------------------------------------------------------------------------
  // makeCase
  // ---------------------------------------------------------------------------------------------

  @Test
  void makeCaseReleasesWithSucceeded() {
    var result = transaction("a").use(this::use).eval();

    assertThat(result).isEqualTo(Result.success("a"));
    assertThat(log).containsExactly("begin a", "use a", "commit a");
  }

  @Test
  void makeCaseReleasesWithFailed() {
    var result = transaction("a").use(_ -> failure("boom")).eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).containsExactly("begin a", "rollback a after Failed");
  }

  @Test
  void makeCaseReleasesWithErrored() {
    var program = transaction("a").use(_ -> raise(IllegalStateException::new));

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(log).containsExactly("begin a", "rollback a after Errored");
  }

  @Test
  void makeCaseReleasesWithCanceledWhenUseIsCancelled() {
    var started = new CompletableFuture<Void>();
    var fiber = transaction("a").use(_ -> {
      started.complete(null);
      return never();
    }).fork().evalOrElseThrow();
    started.join();

    fiber.<Void, Void>cancel().evalOrElseThrow();

    assertThat(log).containsExactly("begin a", "rollback a after Canceled");
  }

  @Test
  void composedResourcesReceiveTheSameOutcomeInReverseOrder() {
    var result = transaction("a")
        .flatMap(_ -> transaction("b"))
        .use(_ -> failure("boom"))
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).containsExactly(
        "begin a", "begin b", "rollback b after Failed", "rollback a after Failed");
  }

  @Test
  void theReleaseSeesTheResultOfUse() {
    var seen = new AtomicReference<Outcome<?, ?>>();
    var result = Resource.<Void, String, String>makeCase(
            success("a"),
            (_, outcome) -> task(() -> seen.set(outcome)))
        .use(value -> success(value.toUpperCase(Locale.ROOT)))
        .eval();

    assertThat(result).isEqualTo(Result.success("A"));
    assertThat(seen.get()).isEqualTo(Outcome.succeeded("A"));
  }

  @Test
  void aFailedNextAcquisitionReleasesThePreviousWithItsError() {
    var result = transaction("a")
        .flatMap(_ -> Resource.<Void, String, String>eval(failure("no b")))
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.failure("no b"));
    assertThat(log).containsExactly("begin a", "rollback a after Failed");
  }

  @Test
  void aNextAcquisitionThatThrowsReleasesThePreviousWithErrored() {
    var program = transaction("a")
        .flatMap(_ -> Resource.<Void, String, String>eval(raise(IllegalStateException::new)))
        .use(this::use);

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
    assertThat(log).containsExactly("begin a", "rollback a after Errored");
  }

  @Test
  void aCancelledWaitInTheNextAcquisitionReleasesThePreviousWithCanceled() {
    var waiting = new CompletableFuture<Void>();
    var fiber = transaction("a")
        .flatMap(_ -> waitingForever(waiting))
        .use(this::use)
        .fork()
        .evalOrElseThrow();
    waiting.join();

    fiber.<Void, Void>cancel().evalOrElseThrow();

    assertThat(log).containsExactly("begin a", "rollback a after Canceled");
  }

  @Test
  void aReleaseFunctionThatThrowsIsLikeAReleaseThatThrows() {
    var inner = Resource.<Void, String, String>makeCase(
        success("b"),
        (_, _) -> {
          throw new IllegalStateException("release");
        });

    var program = resource("a").flatMap(_ -> inner).use(this::use);

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class).hasMessage("release");
    // the outer one is released anyway
    assertThat(log).containsExactly("acquire a", "use b", "release a");
  }

  @Test
  void makeCaseFullReleasesWithTheOutcome() {
    var result = Resource.<Void, String, String>makeCaseFull(
            poll -> poll.apply(success("a")),
            (value, outcome) -> task(() -> log.add("release " + value + " after " + kind(outcome))))
        .use(_ -> failure("boom"))
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).containsExactly("release a after Failed");
  }

  // ---------------------------------------------------------------------------------------------
  // background
  // ---------------------------------------------------------------------------------------------

  @Test
  void backgroundJoinsTheResultOfTheProgram() {
    var result = Resource.<Void, String, Integer>background(success(42))
        .use(join -> join)
        .eval();

    assertThat(result).isEqualTo(Result.success(42));
  }

  @Test
  void backgroundIsCancelledWhenUseEnds() {
    var started = new CompletableFuture<Void>();
    var program = Resource.background(worker(started))
        .use(_ -> pipe(
            task(started::join),
            _ -> task(() -> log.add("use"))));

    program.eval();

    // the release waits for the background program to stop
    assertThat(log).containsExactly("use", "worker stopped");
  }

  @Test
  void backgroundStopsBeforeTheResourcesItDependsOnAreReleased() {
    var started = new CompletableFuture<Void>();
    Program<Void, String, Unit> slowToStop = pipe(
            task(() -> started.complete(null)),
            _ -> Program.<Void, String, Unit>never())
        .ensuring(pipe(
            Program.<Void, Void>sleep(Delay.ofMillis(100)),
            _ -> task(() -> log.add("worker stopped"))));

    var program = resource("a")
        .flatMap(a -> Resource.background(slowToStop).map(_ -> a))
        .use(_ -> task(started::join));

    program.eval();

    assertThat(log).containsExactly("acquire a", "worker stopped", "release a");
  }

  @Test
  void backgroundIsCancelledWhenUseIsCancelled() {
    var started = new CompletableFuture<Void>();
    var program = Resource.background(worker(started)).use(_ -> never());

    var fiber = program.fork().evalOrElseThrow();
    started.join();

    fiber.<Void, Void>cancel().evalOrElseThrow();
    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(log).containsExactly("worker stopped");
  }

  @Test
  void aFailedBackgroundProgramDoesNotFailTheRelease() {
    var stopped = new CompletableFuture<Void>();
    Program<Void, String, Unit> failing = Program.<Void, String, Unit>raise(IllegalStateException::new)
        .ensuring(task(() -> stopped.complete(null)));

    var result = Resource.background(failing)
        .use(_ -> pipe(
            task(stopped::join),
            _ -> success("done")))
        .eval();

    assertThat(result).isEqualTo(Result.success("done"));
  }

  @Test
  void joiningAFailedBackgroundProgramFails() {
    var program = Resource.background(Program.<Void, String, Unit>raise(IllegalStateException::new))
        .use(join -> join);

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class);
  }

  // ---------------------------------------------------------------------------------------------
  // parallel use
  // ---------------------------------------------------------------------------------------------

  @Test
  void resourcesUsedInParallelAreAllReleased() {
    var result = parZip(
        resource("a").use(this::use),
        resource("b").use(this::use),
        String::concat)
        .eval();

    assertThat(result).isEqualTo(Result.success("ab"));
    assertThat(log)
        .hasSize(6)
        .containsSubsequence("acquire a", "use a", "release a")
        .containsSubsequence("acquire b", "use b", "release b");
  }

  @Test
  void aResourceUsedInParallelIsReleasedWhenTheOtherUseFails() {
    var started = new CompletableFuture<Void>();
    var waiting = resource("a").use(_ -> pipe(
        task(() -> started.complete(null)),
        _ -> Program.<Void, String, String>never()));
    var failing = resource("b").use(_ -> pipe(
        task(started::join),
        _ -> Program.<Void, String, String>failure("boom")));

    var result = parZip(waiting, failing, (a, b) -> a + b).eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log)
        .hasSize(4)
        .containsSubsequence("acquire a", "release a")
        .containsSubsequence("acquire b", "release b");
  }

  // ---------------------------------------------------------------------------------------------
  // environment: local, provide and andThen
  // ---------------------------------------------------------------------------------------------

  @Test
  void localAcquiresWithADerivedEnvironment() {
    Resource<String, String, String> connection = connection();

    var result = connection.local(Config::url).use(this::useWithAnyEnvironment).eval(new Config("db"));

    assertThat(result).isEqualTo(Result.success("connection to db"));
    assertThat(log).containsExactly(
        "acquire connection to db", "use connection to db", "release connection to db in db");
  }

  @Test
  void theMapperOfLocalIsCalledOncePerAcquisition() {
    var calls = new AtomicInteger();
    Resource<Config, String, String> resource = connection().local(config -> {
      calls.incrementAndGet();
      return config.url();
    });

    resource.use(this::useWithAnyEnvironment).eval(new Config("db"));
    resource.use(this::useWithAnyEnvironment).eval(new Config("other"));

    assertThat(calls).hasValue(2);
    assertThat(log).contains("release connection to db in db", "release connection to other in other");
  }

  @Test
  void theUseRunsWithItsOwnEnvironment() {
    Resource<Config, String, String> resource = connection().local(Config::url);

    var result = resource.use(_ -> Program.<Config, String, Config>access(config -> config))
        .eval(new Config("db"));

    assertThat(result).isEqualTo(Result.success(new Config("db")));
  }

  @Test
  void theReleaseRunsWithTheEnvironmentOfTheAcquisitionEvenIfTheSourceChanges() {
    var current = new AtomicReference<>("db");
    Resource<AtomicReference<String>, String, String> resource = connection().local(AtomicReference::get);

    // the mapper would give another environment now, but the release keeps the one of the acquisition
    var result = resource.use(value -> pipe(task(() -> current.set("other")), _ -> useWithAnyEnvironment(value)))
        .eval(current);

    assertThat(result).isEqualTo(Result.success("connection to db"));
    assertThat(log).endsWith("release connection to db in db");
  }

  @Test
  void localReleasesWithItsEnvironmentWhenTheUseThrows() {
    Resource<Config, String, String> resource = connection().local(Config::url);

    var program = resource.use(_ -> Program.<Config, String, String>raise(IllegalStateException::new));

    assertThatThrownBy(() -> program.eval(new Config("db"))).isInstanceOf(IllegalStateException.class);
    assertThat(log).containsExactly("acquire connection to db", "release connection to db in db");
  }

  @Test
  void nothingIsAcquiredWhenTheMapperOfLocalThrows() {
    Resource<Config, String, String> resource = connection().local(_ -> {
      throw new IllegalStateException("no url");
    });

    var program = resource.use(this::useWithAnyEnvironment);

    assertThatThrownBy(() -> program.eval(new Config("db")))
        .isInstanceOf(IllegalStateException.class).hasMessage("no url");
    assertThat(log).isEmpty();
  }

  @Test
  void localReleasesWithItsEnvironmentWhenTheUseIsCancelled() {
    var started = new CompletableFuture<Void>();
    Resource<Config, String, String> resource = connection().local(Config::url);
    var program = resource.use(_ -> {
      started.complete(null);
      return Program.<Config, String, String>never();
    });

    var fiber = program.fork().eval(new Config("db")).getOrElseThrow();
    started.join();

    fiber.<Config, Void>cancel().eval(new Config("other")).getOrElseThrow();
    assertThat(fiber.<Config, Void>poll().eval(new Config("other")).getOrElseThrow()).contains(Outcome.canceled());
    assertThat(log).containsExactly("acquire connection to db", "release connection to db in db");
  }

  @Test
  void aCancelledLocalAcquisitionFinishesAndIsReleasedWithItsEnvironment() {
    var acquiring = new CompletableFuture<Void>();
    var gate = new CompletableFuture<Void>();
    Resource<String, String, String> blocking = Resource.make(
        Program.<String, String, String>access(url -> blockUntilOpen(acquiring, gate, "connection to " + url)),
        value -> Program.<String, Void>inspect(url -> log.add("release " + value + " in " + url)));
    var program = blocking.local(Config::url).use(this::useWithAnyEnvironment);

    var future = program.fork().eval(new Config("db")).getOrElseThrow().future();
    acquiring.join();

    assertThat(future.cancel(true)).isTrue();
    gate.complete(null);

    assertThatThrownBy(future::join).isInstanceOf(CancellationException.class);
    assertThat(log).containsExactly("acquire connection to db", "release connection to db in db");
  }

  @Test
  void aPolledWaitInALocalAcquisitionCanBeCancelled() {
    var waiting = new CompletableFuture<Void>();
    var program = waitingForUrl(waiting).local(Config::url).use(this::useWithAnyEnvironment);

    var fiber = program.fork().eval(new Config("db")).getOrElseThrow();
    waiting.join();

    fiber.<Config, Void>cancel().eval(new Config("db")).getOrElseThrow();
    assertThat(fiber.<Config, Void>poll().eval(new Config("db")).getOrElseThrow()).contains(Outcome.canceled());
    assertThat(log).isEmpty(); // nothing was acquired, so nothing is released
  }

  @Test
  void aPolledWaitInTheNextResourceOfAndThenCanBeCancelledAndReleasesThePrevious() {
    var waiting = new CompletableFuture<Void>();
    var program = connection().local(Config::url).andThen(waitingForUrl(waiting)).use(this::useWithAnyEnvironment);

    var fiber = program.fork().eval(new Config("db")).getOrElseThrow();
    waiting.join();

    fiber.<Config, Void>cancel().eval(new Config("db")).getOrElseThrow();
    assertThat(fiber.<Config, Void>poll().eval(new Config("db")).getOrElseThrow()).contains(Outcome.canceled());
    assertThat(log).containsExactly("acquire connection to db", "release connection to db in db");
  }

  @Test
  void eachResourceOfAChainIsReleasedWithItsOwnEnvironment() {
    Resource<Config, String, Database> database = Resource.make(
        Program.<Config, String, Database>access(config -> new Database(config.url())),
        db -> Program.<Config, Void>inspect(config -> log.add("release " + db + " with " + config)));
    Resource<Database, String, Repository> repository = Resource.make(
        Program.<Database, String, Repository>access(Repository::new),
        repo -> Program.<Database, Void>inspect(db -> log.add("release " + repo + " with " + db)));
    Resource<Repository, String, String> service = Resource.make(
        Program.<Repository, String, String>access(repo -> "service of " + repo.database().url()),
        value -> Program.<Repository, Void>inspect(repo -> log.add("release " + value + " with " + repo)));

    var result = database.andThen(repository).andThen(service).use(this::useWithAnyEnvironment)
        .eval(new Config("db"));

    assertThat(result).isEqualTo(Result.success("service of db"));
    assertThat(log).containsExactly(
        "use service of db",
        "release service of db with Repository[database=Database[url=db]]",
        "release Repository[database=Database[url=db]] with Database[url=db]",
        "release Database[url=db] with Config[url=db]");
  }

  @Test
  void nothingIsReleasedWhenTheFirstResourceOfAChainFails() {
    Resource<Config, String, String> failing = Resource.<String, String, String>eval(failure("down"))
        .local(Config::url);

    var result = failing.andThen(repository("users")).use(this::useWithAnyEnvironment)
        .eval(new Config("db"));

    assertThat(result).isEqualTo(Result.failure("down"));
    assertThat(log).isEmpty();
  }

  @Test
  void provideIgnoresTheEnvironmentOfTheUse() {
    Resource<Void, String, String> resource = connection().provide("db");

    var result = resource.use(this::useWithAnyEnvironment).eval();

    assertThat(result).isEqualTo(Result.success("connection to db"));
    assertThat(log).containsExactly(
        "acquire connection to db", "use connection to db", "release connection to db in db");
  }

  @Test
  void andThenAcquiresTheNextResourceWithTheValueAsItsEnvironment() {
    Resource<String, String, String> repository = repository("users");

    var result = connection().andThen(repository).use(this::useWithAnyEnvironment).eval("db");

    assertThat(result).isEqualTo(Result.success("users in connection to db"));
    assertThat(log).containsExactly(
        "acquire connection to db",
        "acquire users in connection to db",
        "use users in connection to db",
        "release users in connection to db",
        "release connection to db in db");
  }

  @Test
  void andThenReleasesTheFirstResourceWhenTheNextOneFails() {
    Resource<String, String, String> failing = Resource.eval(failure("no table"));

    var result = connection().andThen(failing).use(this::useWithAnyEnvironment).eval("db");

    assertThat(result).isEqualTo(Result.failure("no table"));
    assertThat(log).containsExactly("acquire connection to db", "release connection to db in db");
  }

  @Test
  void andThenReleasesTheFirstResourceWhenTheNextOneThrows() {
    Resource<String, String, String> throwing = Resource.eval(raise(IllegalStateException::new));

    var program = connection().andThen(throwing).use(this::useWithAnyEnvironment);

    assertThatThrownBy(() -> program.eval("db")).isInstanceOf(IllegalStateException.class);
    assertThat(log).containsExactly("acquire connection to db", "release connection to db in db");
  }

  @Test
  void andThenChainsSeveralResources() {
    Resource<Config, String, String> chain = connection().local(Config::url)
        .andThen(repository("users"))
        .andThen(repository("cache"));

    var result = chain.use(this::useWithAnyEnvironment).eval(new Config("db"));

    assertThat(result).isEqualTo(Result.success("cache in users in connection to db"));
    assertThat(log).containsExactly(
        "acquire connection to db",
        "acquire users in connection to db",
        "acquire cache in users in connection to db",
        "use cache in users in connection to db",
        "release cache in users in connection to db",
        "release users in connection to db",
        "release connection to db in db");
  }

  @Test
  void flatMapSharesAValueBetweenResources() {
    Resource<String, String, String> both = connection().flatMap(connection -> Combine.zip(
        repository("users").<String>provide(connection),
        repository("audit").<String>provide(connection),
        (users, audit) -> users + " and " + audit));

    var result = both.use(this::useWithAnyEnvironment).eval("db");

    assertThat(result).isEqualTo(Result.success("users in connection to db and audit in connection to db"));
    assertThat(log).containsOnlyOnce("acquire connection to db");
    assertThat(log.getLast()).isEqualTo("release connection to db in db");
  }

  // ---------------------------------------------------------------------------------------------
  // zip and parZip
  // ---------------------------------------------------------------------------------------------

  @Test
  void parZipAcquiresBothInParallel() {
    // each acquisition waits for the other one to start, so they only meet if they run in parallel
    var bothStarted = new CountDownLatch(2);
    Resource<Void, String, Boolean> meeting = Resource.from(
        supply(() -> meet(bothStarted)), _ -> {});

    var result = parZip(meeting, meeting, Tuple2::tuple).use(Program::success).eval();

    assertThat(result).isEqualTo(Result.success(Tuple2.tuple(true, true)));
  }

  @Test
  void parZipReleasesTheSecondResourceBeforeTheFirst() {
    var result = parZip(resource("a"), resource("b"), Tuple2::tuple)
        .use(tuple -> use(tuple.first() + tuple.second()))
        .eval();

    assertThat(result).isEqualTo(Result.success("ab"));
    assertThat(log.subList(0, 2)).containsExactlyInAnyOrder("acquire a", "acquire b");
    assertThat(log.subList(2, log.size())).containsExactly("use ab", "release b", "release a");
  }

  @Test
  void parZipReleasesTheFirstResourceWhenTheSecondFails() {
    var result = parZip(
            resource("a"),
            Resource.<Void, String, String>eval(failure("boom")),
            Tuple2::tuple)
        .use(tuple -> use(tuple.first()))
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void parZipReleasesTheSecondResourceWhenTheFirstFails() {
    var result = parZip(
            Resource.<Void, String, String>eval(failure("boom")),
            resource("b"),
            Tuple2::tuple)
        .use(tuple -> use(tuple.second()))
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).containsExactly("acquire b", "release b");
  }

  @Test
  void parZipReleasesTheFirstResourceWhenTheSecondThrows() {
    var program = parZip(
            resource("a"),
            Resource.<Void, String, String>eval(raise(() -> new IllegalStateException("boom"))),
            Tuple2::tuple)
        .use(tuple -> use(tuple.first()));

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class).hasMessage("boom");
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void theReleaseOfTheFirstResourceOfParZipGetsTheFailureOfTheSecond() {
    var result = parZip(
            transaction("a"),
            Resource.<Void, String, String>eval(failure("boom")),
            Tuple2::tuple)
        .use(tuple -> use(tuple.first()))
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).containsExactly("begin a", "rollback a after Failed");
  }

  @Test
  void whenBothAcquisitionsOfParZipFailTheFirstErrorGoesOn() {
    var result = parZip(
            Resource.<Void, String, String>eval(failure("first")),
            Resource.<Void, String, String>eval(failure("second")),
            Tuple2::tuple)
        .use(tuple -> use(tuple.first()))
        .eval();

    assertThat(result).isEqualTo(Result.failure("first"));
  }

  @Test
  void whenBothAcquisitionsOfParZipThrowTheSecondExceptionIsSuppressed() {
    var program = parZip(
            Resource.<Void, String, String>eval(raise(() -> new IllegalStateException("first"))),
            Resource.<Void, String, String>eval(raise(() -> new IllegalArgumentException("second"))),
            Tuple2::tuple)
        .use(tuple -> use(tuple.first()));

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalStateException.class).hasMessage("first")
        .satisfies(e -> assertThat(e.getSuppressed()).singleElement()
            .isInstanceOf(IllegalArgumentException.class));
  }

  @Test
  void aCancelledParZipFinishesBothAcquisitionsAndReleasesThem() throws Exception {
    var acquiringA = new CompletableFuture<Void>();
    var acquiringB = new CompletableFuture<Void>();
    var gate = new CompletableFuture<Void>();
    var program = parZip(
            Resource.<Void, String, String>from(
                supply(() -> blockUntilOpen(acquiringA, gate, "a")), a -> log.add("release " + a)),
            Resource.<Void, String, String>from(
                supply(() -> blockUntilOpen(acquiringB, gate, "b")), b -> log.add("release " + b)),
            Tuple2::tuple)
        .use(tuple -> use(tuple.first()));

    var future = program.fork().evalOrElseThrow().future();
    // both must be acquiring at the same time: with a timeout, so the test fails if they aren't
    acquiringA.get(5, TimeUnit.SECONDS);
    acquiringB.get(5, TimeUnit.SECONDS);

    assertThat(future.cancel(true)).isTrue();
    gate.complete(null);

    assertThatThrownBy(future::join).isInstanceOf(CancellationException.class);
    assertThat(log).containsExactlyInAnyOrder("acquire a", "acquire b", "release a", "release b");
    assertThat(log).doesNotContain("use a");
  }

  @Test
  void aPolledWaitInTheSecondResourceOfParZipCanBeCancelledAndTheFirstIsReleased() throws Exception {
    var waiting = new CompletableFuture<Void>();
    var acquired = new CountDownLatch(1);
    var program = parZip(resource("a").map(acquiredBy(acquired)), waitingForever(waiting), Tuple2::tuple)
        .use(tuple -> use(tuple.first()));

    var fiber = program.fork().evalOrElseThrow();
    waiting.join();
    // the first could be cancelled before it starts, and then there would be nothing to release
    assertThat(acquired.await(5, TimeUnit.SECONDS)).isTrue();

    fiber.<Void, Void>cancel().evalOrElseThrow();
    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void aCancelledParZipStopsThePolledWaitOfTheSecondWithoutWaitingForTheFirst() throws Exception {
    var acquiringA = new CompletableFuture<Void>();
    var gate = new CompletableFuture<Void>();
    var waitingB = new CompletableFuture<Void>();
    var stoppedB = new CompletableFuture<Void>();
    Resource<Void, String, String> polled = Resource.makeFull(
        poll -> pipe(
            task(() -> waitingB.complete(null)),
            _ -> poll.apply(Program.<Void, String, String>never()
                .onCancel(task(() -> stoppedB.complete(null))))),
        value -> task(() -> log.add("release " + value)));
    var program = parZip(
            Resource.<Void, String, String>from(
                supply(() -> blockUntilOpen(acquiringA, gate, "a")), a -> log.add("release " + a)),
            polled,
            Tuple2::tuple)
        .use(tuple -> use(tuple.first()));

    var future = program.fork().evalOrElseThrow().future();
    acquiringA.get(5, TimeUnit.SECONDS);
    waitingB.get(5, TimeUnit.SECONDS);
    future.cancel(true);

    // the polled wait stops while the first acquisition is still blocked
    stoppedB.get(5, TimeUnit.SECONDS);
    gate.complete(null);

    assertThatThrownBy(future::join).isInstanceOf(CancellationException.class);
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void anExceptionOfTheFirstReleaseReplacesTheErrorOfTheSecondAcquisition() {
    Resource<Void, String, String> throwingRelease = Resource.make(
        success("a"), _ -> raise(() -> new IllegalStateException("release")));

    var program = parZip(
            throwingRelease,
            Resource.<Void, String, String>eval(failure("boom")),
            Tuple2::tuple)
        .use(tuple -> use(tuple.first()));

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class).hasMessage("release");
  }

  @Test
  void anExceptionOfTheFirstReleaseIsSuppressedByTheExceptionOfTheSecondAcquisition() {
    Resource<Void, String, String> throwingRelease = Resource.make(
        success("a"), _ -> raise(() -> new IllegalArgumentException("release")));

    var program = parZip(
            throwingRelease,
            Resource.<Void, String, String>eval(raise(() -> new IllegalStateException("boom"))),
            Tuple2::tuple)
        .use(tuple -> use(tuple.first()));

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalStateException.class).hasMessage("boom")
        .satisfies(e -> assertThat(e.getSuppressed()).singleElement()
            .isInstanceOf(IllegalArgumentException.class));
  }

  @Test
  void whenTheFirstAcquisitionOfParZipFailsAndTheSecondThrowsTheExceptionGoesOn() {
    var program = parZip(
            Resource.<Void, String, String>eval(failure("first")),
            Resource.<Void, String, String>eval(raise(() -> new IllegalStateException("second"))),
            Tuple2::tuple)
        .use(tuple -> use(tuple.first()));

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class).hasMessage("second");
  }

  @Test
  void whenTheFirstAcquisitionOfParZipThrowsAndTheSecondFailsTheExceptionGoesOn() {
    var program = parZip(
            Resource.<Void, String, String>eval(raise(() -> new IllegalStateException("first"))),
            Resource.<Void, String, String>eval(failure("second")),
            Tuple2::tuple)
        .use(tuple -> use(tuple.first()));

    assertThatThrownBy(program::eval).isInstanceOf(IllegalStateException.class).hasMessage("first");
  }

  @Test
  void zipAcquiresSequentiallyAndReleasesInReverseOrder() {
    var result = Combine.zip(resource("a"), resource("b"), resource("c"), (a, b, c) -> a + b + c)
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.success("abc"));
    assertThat(log).containsExactly(
        "acquire a", "acquire b", "acquire c", "use abc", "release c", "release b", "release a");
  }

  @Test
  void zipAcquiresNineResourcesInOrderAndReleasesThemInReverseOrder() {
    var result = Combine.zip(
            resource("1"), resource("2"), resource("3"), resource("4"), resource("5"),
            resource("6"), resource("7"), resource("8"), resource("9"),
            (a, b, c, d, e, f, g, h, i) -> a + b + c + d + e + f + g + h + i)
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.success("123456789"));
    assertThat(log).containsExactly(
        "acquire 1", "acquire 2", "acquire 3", "acquire 4", "acquire 5",
        "acquire 6", "acquire 7", "acquire 8", "acquire 9",
        "use 123456789",
        "release 9", "release 8", "release 7", "release 6", "release 5",
        "release 4", "release 3", "release 2", "release 1");
  }

  @Test
  void zipReleasesTheAcquiredResourcesAndStopsWhenOneFails() {
    var result = Combine.zip(
            resource("a"), Resource.<Void, String, String>eval(failure("boom")), resource("c"),
            (a, b, c) -> a + b + c)
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).containsExactly("acquire a", "release a");
  }

  @Test
  void parZipAcquiresThreeResourcesInParallel() {
    var allStarted = new CountDownLatch(3);
    Resource<Void, String, Boolean> meeting = Resource.from(supply(() -> meet(allStarted)), _ -> {});

    var result = parZip(meeting, meeting, meeting, (a, b, c) -> a && b && c).use(Program::success).eval();

    assertThat(result).isEqualTo(Result.success(true));
  }

  @Test
  void parZipReleasesThreeResourcesInReverseOrder() {
    var result = parZip(resource("a"), resource("b"), resource("c"), (a, b, c) -> a + b + c)
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.success("abc"));
    assertThat(log.subList(0, 3)).containsExactlyInAnyOrder("acquire a", "acquire b", "acquire c");
    assertThat(log.subList(3, log.size())).containsExactly("use abc", "release c", "release b", "release a");
  }

  @Test
  void parZipReleasesTheOtherTwoWhenTheMiddleOneFails() {
    var result = parZip(
            resource("a"), Resource.<Void, String, String>eval(failure("boom")), resource("c"),
            (a, b, c) -> a + b + c)
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).containsExactlyInAnyOrder("acquire a", "acquire c", "release a", "release c");
  }

  @Test
  void whenThreeAcquisitionsOfParZipFailTheFirstExceptionGoesOnWithTheOthersSuppressed() {
    var program = parZip(
            Resource.<Void, String, String>eval(failure("error")),
            Resource.<Void, String, String>eval(raise(() -> new IllegalStateException("second"))),
            Resource.<Void, String, String>eval(raise(() -> new IllegalArgumentException("third"))),
            (a, b, c) -> a + b + c)
        .use(this::use);

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalStateException.class).hasMessage("second")
        .satisfies(e -> assertThat(e.getSuppressed()).singleElement()
            .isInstanceOf(IllegalArgumentException.class));
  }

  @Test
  void aPolledWaitInTheThirdResourceOfParZipCanBeCancelledAndTheOthersAreReleased() throws Exception {
    var waiting = new CompletableFuture<Void>();
    var acquired = new CountDownLatch(2);
    var program = parZip(
            resource("a").map(acquiredBy(acquired)),
            resource("b").map(acquiredBy(acquired)),
            waitingForever(waiting),
            (a, b, c) -> a + b + c)
        .use(this::use);

    var fiber = program.fork().evalOrElseThrow();
    waiting.join();
    // the others could be cancelled before they start, and then there would be nothing to release
    assertThat(acquired.await(5, TimeUnit.SECONDS)).isTrue();

    fiber.<Void, Void>cancel().evalOrElseThrow();
    assertThat(fiber.<Void, Void>poll().evalOrElseThrow()).contains(Outcome.canceled());
    assertThat(log).containsExactlyInAnyOrder("acquire a", "acquire b", "release a", "release b");
  }

  record Infrastructure(String database, String http, String cache) {}

  @Test
  void parZipBuildsARecordWithTheValues() {
    var result = parZip(resource("db"), resource("http"), resource("cache"), Infrastructure::new)
        .use(Program::success)
        .eval();

    assertThat(result).isEqualTo(Result.success(new Infrastructure("db", "http", "cache")));
  }
  @Test
  void whenTheFinisherOfParZipThrowsBothResourcesAreReleasedAndTheExceptionGoesOn() {
    var program = parZip(resource("a"), resource("b"), ResourceTest::cannotBuild)
        .use(this::use);

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalStateException.class).hasMessage("cannot build ab");
    assertThat(log.subList(2, log.size())).containsExactly("release b", "release a");
  }

  @Test
  void whenTheFinisherOfZipThrowsBothResourcesAreReleasedAndTheExceptionGoesOn() {
    var program = Combine.zip(resource("a"), resource("b"), ResourceTest::cannotBuild)
        .use(this::use);

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalStateException.class).hasMessage("cannot build ab");
    assertThat(log).containsExactly("acquire a", "acquire b", "release b", "release a");
  }

  // memoize

  @Test
  void memoizeAcquiresOnceForSeveralUses() {
    var result = resource("a").memoize()
        .flatMap(shared -> Combine.zip(shared, shared, String::concat))
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.success("aa"));
    assertThat(log).containsExactly("acquire a", "use aa", "release a");
  }

  @Test
  void memoizeAcquiresNothingIfTheSharedResourceIsNotUsed() {
    var result = resource("a").memoize().use(_ -> success("nothing")).eval();

    assertThat(result).isEqualTo(Result.success("nothing"));
    assertThat(log).isEmpty();
  }

  @Test
  void memoizeReleasesWhenTheOuterResourceEndsAfterAllTheUses() {
    var result = resource("a").memoize()
        .use(shared -> pipe(
            shared.use(a -> use(a + "1")),
            _ -> shared.use(a -> use(a + "2"))))
        .eval();

    assertThat(result).isEqualTo(Result.success("a2"));
    assertThat(log).containsExactly("acquire a", "use a1", "use a2", "release a");
  }

  @Test
  void memoizeAcquiresOnceWhenTheSharedResourceIsUsedInParallel() {
    var acquisitions = new AtomicInteger();
    Resource<Void, String, String> slow = Resource.from(
        pipe(
            task(acquisitions::incrementAndGet),
            _ -> Program.sleep(Delay.ofMillis(100)),
            _ -> success("a")),
        a -> log.add("release " + a));

    var result = slow.memoize()
        .flatMap(shared -> parZip(shared, shared, String::concat))
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.success("aa"));
    assertThat(acquisitions).hasValue(1);
    assertThat(log).containsExactly("use aa", "release a");
  }

  @Test
  void whenTheAcquisitionOfAMemoizedResourceFailsEveryUseFailsWithoutTryingAgain() {
    var attempts = new AtomicInteger();
    Resource<Void, String, String> failing = Resource.eval(suspend(() -> {
      attempts.incrementAndGet();
      return failure("boom");
    }));

    var result = failing.memoize()
        .use(shared -> Combine.recover(
            shared.use(this::use),
            _ -> shared.use(this::use)))
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(attempts).hasValue(1);
  }

  @Test
  void whenTheAcquisitionOfAMemoizedResourceThrowsParZipDoesNotSuppressTheExceptionInItself() {
    Resource<Void, String, String> throwing = Resource.eval(raise(() -> new IllegalStateException("boom")));

    var program = throwing.memoize()
        .flatMap(shared -> parZip(shared, shared, String::concat))
        .use(this::use);

    assertThatThrownBy(program::eval)
        .isInstanceOf(IllegalStateException.class).hasMessage("boom")
        .satisfies(e -> assertThat(e.getSuppressed()).isEmpty());
  }

  @Test
  void usingTheMemoizedResourceAfterTheOuterOneIsReleasedFailsWithoutAcquiring() {
    var escaped = resource("a").memoize().use(Program::success).eval().getOrElseThrow();

    assertThatThrownBy(() -> escaped.use(this::use).eval())
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("memoized resource used after it was released");
    assertThat(log).isEmpty();
  }

  @Test
  void usingTheMemoizedResourceAgainAfterTheOuterOneIsReleasedFails() {
    var escaped = resource("a").memoize()
        .use(shared -> pipe(shared.use(this::use), _ -> success(shared)))
        .eval()
        .getOrElseThrow();

    assertThatThrownBy(() -> escaped.use(this::use).eval())
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("memoized resource used after it was released");
    assertThat(log).containsExactly("acquire a", "use a", "release a");
  }

  @Test
  void whenTheFirstAcquisitionIsCancelledAUseThatWasWaitingForItAcquiresAgain() {
    var attempts = new AtomicInteger();
    var waitingFirst = new CompletableFuture<Void>();
    Resource<Void, String, String> firstWaitsForever = Resource.makeFull(
        poll -> suspend(() -> attempts.incrementAndGet() == 1
            ? pipe(task(() -> waitingFirst.complete(null)), _ -> poll.apply(never()))
            : success("a")),
        a -> task(() -> log.add("release " + a)));

    var result = firstWaitsForever.memoize()
        .use(shared -> pipe(
            shared.use(this::use).fork(),
            first -> pipe(
                task(waitingFirst::join),
                // the second use waits for the acquisition of the first one
                _ -> shared.use(this::use).fork(),
                second -> pipe(
                    Program.sleep(Delay.ofMillis(100)),
                    _ -> first.<Void, String>cancel(),
                    _ -> second.join()))))
        .eval();

    assertThat(result).isEqualTo(Result.success("a"));
    assertThat(attempts).hasValue(2);
    assertThat(log).containsExactly("use a", "release a");
  }

  @Test
  void theOuterReleaseWaitsForAnAcquisitionInProgressAndReleasesIt() throws Exception {
    var acquiring = new CompletableFuture<Void>();
    var gate = new CompletableFuture<Void>();
    Resource<Void, String, String> gated = Resource.from(
        supply(() -> blockUntilOpen(acquiring, gate, "a")), a -> log.add("release " + a));

    var outer = gated.memoize()
        .use(shared -> pipe(
            // a use that outlives the outer one, still acquiring when the outer one ends
            shared.use(this::use).forkDaemon(),
            _ -> task(acquiring::join),
            _ -> success("done")))
        .fork()
        .evalOrElseThrow()
        .future();

    Thread.sleep(100);
    assertThat(outer).isNotDone();

    gate.complete(null);

    assertThat(outer.get(5, TimeUnit.SECONDS)).isEqualTo(Result.success("done"));
    assertThat(log).containsSubsequence("acquire a", "release a");
    assertThat(log).containsOnlyOnce("acquire a", "release a");
  }

  @Test
  void eachUseOfTheOuterResourceAcquiresAgain() {
    var memoized = resource("a").memoize().flatMap(shared -> shared);

    memoized.use(this::use).eval();
    memoized.use(this::use).eval();

    assertThat(log).containsExactly("acquire a", "use a", "release a", "acquire a", "use a", "release a");
  }

  @Test
  void theMemoizedResourceIsReleasedWithTheOutcomeOfTheOuterUse() {
    var result = transaction("a").memoize()
        .use(shared -> shared.use(_ -> Program.<Void, String, String>failure("boom")))
        .eval();

    assertThat(result).isEqualTo(Result.failure("boom"));
    assertThat(log).containsExactly("begin a", "rollback a after Failed");
  }

  @Test
  void whenTheAcquisitionOfAMemoizedResourceIsCancelledTheNextUseTriesAgain() {
    var attempts = new AtomicInteger();
    var waiting = new CompletableFuture<Void>();
    Resource<Void, String, String> firstWaitsForever = Resource.makeFull(
        poll -> suspend(() -> attempts.incrementAndGet() == 1
            ? pipe(task(() -> waiting.complete(null)), _ -> poll.apply(never()))
            : success("a")),
        a -> task(() -> log.add("release " + a)));

    var result = firstWaitsForever.memoize()
        .use(shared -> pipe(
            shared.use(this::use).fork(),
            fiber -> pipe(
                task(waiting::join),
                _ -> fiber.<Void, String>cancel(),
                _ -> shared.use(this::use))))
        .eval();

    assertThat(result).isEqualTo(Result.success("a"));
    assertThat(attempts).hasValue(2);
    assertThat(log).containsExactly("use a", "release a");
  }

  @Test
  void parZipAcquiresNineResourcesInParallel() {
    var allStarted = new CountDownLatch(9);
    Resource<Void, String, Boolean> meeting = Resource.from(supply(() -> meet(allStarted)), _ -> {});

    var result = parZip(
            meeting, meeting, meeting, meeting, meeting, meeting, meeting, meeting, meeting,
            (a, b, c, d, e, f, g, h, i) -> a && b && c && d && e && f && g && h && i)
        .use(Program::success)
        .eval();

    assertThat(result).isEqualTo(Result.success(true));
  }

  @Test
  void parZipKeepsThePositionsOfNineValuesAndReleasesThemInReverseOrder() {
    var result = parZip(
            resource("1"), resource("2"), resource("3"), resource("4"), resource("5"),
            resource("6"), resource("7"), resource("8"), resource("9"),
            (a, b, c, d, e, f, g, h, i) -> a + b + c + d + e + f + g + h + i)
        .use(this::use)
        .eval();

    assertThat(result).isEqualTo(Result.success("123456789"));
    assertThat(log.subList(10, log.size())).containsExactly(
        "release 9", "release 8", "release 7", "release 6", "release 5",
        "release 4", "release 3", "release 2", "release 1");
  }


  @Test
  void bothAcquisitionsOfParZipSeeTheEnvironment() {
    var result = parZip(connection(), connection(), Tuple2::tuple)
        .use(tuple -> useWithAnyEnvironment(tuple.first() + " and " + tuple.second()))
        .eval("db");

    assertThat(result).isEqualTo(Result.success("connection to db and connection to db"));
    assertThat(log).containsOnly(
        "acquire connection to db", "use connection to db and connection to db", "release connection to db in db");
  }

  @Test
  void withVirtualTimeParZipTakesAsLongAsTheSlowestAcquisition() throws InterruptedException {
    var hour = Delay.ofHours(1);
    Resource<Void, String, String> slow = Resource.eval(Combine.delayed(hour, () -> "slow"));
    Resource<Void, String, String> slower = Resource.eval(Combine.delayed(Delay.ofHours(2), () -> "slower"));

    var parallel = TestClock.create().run(parZip(slow, slower, Tuple2::tuple).use(Program::success).timed());
    var sequential = TestClock.create().run(Combine.zip(slow, slower, Tuple2::tuple).use(Program::success).timed());

    assertThat(parallel.getOrElseThrow().duration()).isEqualTo(java.time.Duration.ofHours(2));
    assertThat(sequential.getOrElseThrow().duration()).isEqualTo(java.time.Duration.ofHours(3));
  }

  // ---------------------------------------------------------------------------------------------
  // helpers
  // ---------------------------------------------------------------------------------------------

  // a resource that commits when the use succeeds, and rolls back otherwise
  private Resource<Void, String, String> transaction(String name) {
    return Resource.makeCase(
        supply(() -> {
          log.add("begin " + name);
          return name;
        }),
        (value, outcome) -> task(() -> log.add(outcome instanceof Outcome.Succeeded
            ? "commit " + value
            : "rollback " + value + " after " + kind(outcome))));
  }

  private static String kind(Outcome<?, ?> outcome) {
    return outcome.getClass().getSimpleName();
  }

  // a resource whose acquisition signals it's waiting and then waits forever, but cancelably
  private static String cannotBuild(String a, String b) {
    throw new IllegalStateException("cannot build " + a + b);
  }

  private static UnaryOperator<String> acquiredBy(CountDownLatch acquired) {
    return value -> {
      acquired.countDown();
      return value;
    };
  }

  private Resource<Void, String, String> waitingForever(CompletableFuture<Void> waiting) {
    return Resource.makeFull(
        poll -> pipe(
            task(() -> waiting.complete(null)),
            _ -> poll.apply(never())),
        value -> task(() -> log.add("release " + value)));
  }

  // a background program that signals it has started, waits forever and logs when it stops
  private Program<Void, String, Unit> worker(CompletableFuture<Void> started) {
    return pipe(
            task(() -> started.complete(null)),
            _ -> Program.<Void, String, Unit>never())
        .ensuring(task(() -> log.add("worker stopped")));
  }

  record Config(String url) {}

  record Database(String url) {}

  record Repository(Database database) {}

  // a resource that needs a url, and whose acquisition signals it's waiting and then waits forever,
  // but cancelably
  private Resource<String, String, String> waitingForUrl(CompletableFuture<Void> waiting) {
    return Resource.makeFull(
        poll -> pipe(
            task(() -> waiting.complete(null)),
            _ -> poll.apply(Program.<String, String, String>never())),
        value -> task(() -> log.add("release " + value)));
  }

  // a resource that needs a url as its environment, and whose release logs the environment it sees
  private Resource<String, String, String> connection() {
    return Resource.make(
        Program.<String, String, String>access(url -> {
          log.add("acquire connection to " + url);
          return "connection to " + url;
        }),
        value -> Program.<String, Void>inspect(url -> log.add("release " + value + " in " + url)));
  }

  // a resource that needs a connection as its environment
  private Resource<String, String, String> repository(String name) {
    return Resource.make(
        Program.<String, String, String>access(connection -> {
          log.add("acquire " + name + " in " + connection);
          return name + " in " + connection;
        }),
        value -> task(() -> log.add("release " + value)));
  }

  private <S> Program<S, String, String> useWithAnyEnvironment(String value) {
    return pipe(
        task(() -> log.add("use " + value)),
        _ -> success(value));
  }

  private Resource<Void, String, String> resource(String name) {
    return Resource.from(
        supply(() -> {
          log.add("acquire " + name);
          return name;
        }),
        value -> log.add("release " + value));
  }

  // counts this acquisition as started and waits for the rest: true if they all started in time
  private static boolean meet(CountDownLatch started) {
    started.countDown();
    try {
      return started.await(5, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }

  // an acquisition that signals it has started and then waits until the test opens the gate
  private String blockUntilOpen(
      CompletableFuture<Void> acquiring, CompletableFuture<Void> gate, String name) {
    acquiring.complete(null);
    gate.join();
    log.add("acquire " + name);
    return name;
  }

  private Program<Void, String, String> use(String value) {
    return pipe(
        task(() -> log.add("use " + value)),
        _ -> success(value)
        );
  }
}
