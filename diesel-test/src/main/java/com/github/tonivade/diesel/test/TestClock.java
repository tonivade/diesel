/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.test;

import static java.util.Objects.requireNonNull;

import com.github.tonivade.diesel.Clock;
import com.github.tonivade.diesel.Delay;
import com.github.tonivade.diesel.Fiber;
import com.github.tonivade.diesel.Program;
import com.github.tonivade.diesel.Result;
import com.github.tonivade.diesel.internal.Scheduler;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;

import org.jspecify.annotations.Nullable;

/**
 * A clock for tests, that moves without waiting. The programs evaluated with it use its time for
 * their delays, like in {@code sleep}, {@code timeout}, {@code retry}, and {@code repeat}, and to
 * measure time with {@code timed}.
 *
 * <p>{@link #run(Program)} moves the clock until the program ends:
 *
 * <pre>{@code
 * var clock = TestClock.create();
 *
 * var result = clock.run(request.retry(3, Delay.ofHours(1)).timed());
 * }</pre>
 *
 * <p>{@link #evalAsync(Program)} starts the program, and the test moves the clock with
 * {@link #advance(Delay)}, to check what happens in between:
 *
 * <pre>{@code
 * var future = clock.evalAsync(program);
 *
 * clock.advance(Delay.ofMinutes(59));
 * assertThat(future.isDone()).isFalse();
 * clock.advance(Delay.ofMinutes(1));
 * assertThat(future.isDone()).isTrue();
 * }</pre>
 *
 * <p>It's also a {@link Clock.Service}, with the same time. The programs that read it from their
 * context, like with {@link Clock#now()}, need it there: {@code clock.run(Clock.now(), clock)}.
 *
 * <p>The clock moves from one delay to the next, and only when all the programs are idle: each one
 * has finished, or waits for a delay or for another program. So a program sees the time at which its
 * delay expires, and everything it does then happens before the next delay.
 *
 * <p>Keep in mind that:
 * <ul>
 *   <li>Only the delays of the library are virtual. {@code Thread.sleep} takes real time, and the
 *   clock waits for it, up to 5 seconds.</li>
 *   <li>A program that waits for something external, like a future completed by another library,
 *   looks idle, so the clock doesn't wait for it. Replace it in the test.</li>
 *   <li>To limit the programs that run at the same time, use {@link #executor(int)}. With any other
 *   executor, the clock can't know if a queued program is about to start, or if it needs the thread
 *   of one that is waiting. It gives it 50 milliseconds of real time, so it can move too early if
 *   the machine is very busy. The default executor doesn't have this problem.</li>
 *   <li>Create one for each test: the programs that are still running keep using it.</li>
 * </ul>
 */
public final class TestClock implements Clock.Service {

  private final VirtualScheduler scheduler = new VirtualScheduler();
  private final Instant start;

  private TestClock(Instant start) {
    this.start = requireNonNull(start);
  }

  /**
   * Creates a clock that starts at {@link Instant#EPOCH}.
   *
   * @return a new clock
   */
  public static TestClock create() {
    return create(Instant.EPOCH);
  }

  /**
   * Creates a clock that starts at the given instant.
   *
   * @param start the initial time of the clock
   * @return a new clock
   */
  public static TestClock create(Instant start) {
    return new TestClock(start);
  }

  /**
   * Evaluates a program that doesn't need a context, see {@link #run(Program, Object)}.
   *
   * @param program the program to evaluate
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return the result of the program
   * @throws InterruptedException if the current thread is interrupted while it waits
   */
  public <S, E, T> Result<E, T> run(Program<S, E, T> program) throws InterruptedException {
    return run(program, null);
  }

  /**
   * Evaluates the program in another thread, moving the clock each time all the programs are idle,
   * until it ends. If the program throws an exception, it throws the same one.
   *
   * <p>It doesn't wait for the programs that are still running when this one ends, like the ones
   * started with {@code forkDaemon}.
   *
   * <p>The program has to end: with one that never does, like a {@code repeat} without a limit, the
   * clock moves forever. Use {@link #evalAsync(Program, Object)} and {@link #advance(Delay)} for it.
   *
   * <p>If it throws an {@link AssertionError}, the program isn't cancelled: its finalizers don't
   * run, and it goes on if what it waits for happens later. To cancel it, start it with
   * {@link #evalAsync(Program, Object)} and cancel its future.
   *
   * @param program the program to evaluate
   * @param state the context of the program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return the result of the program
   * @throws InterruptedException if the current thread is interrupted while it waits
   * @throws AssertionError if the program waits for something that the clock can't wake up, or works
   *     for more than 5 seconds of real time without waiting
   */
  public <S, E, T> Result<E, T> run(Program<S, E, T> program, @Nullable S state) throws InterruptedException {
    requireNonNull(program);
    var future = new CompletableFuture<Result<E, T>>();
    scheduler.execute(Scheduler.DEFAULT_EXECUTOR, () -> {
      try {
        future.complete(ScopedValue.where(Scheduler.CURRENT, scheduler).call(() -> program.eval(state)));
      } catch (Throwable error) {
        future.completeExceptionally(error);
      }
    });
    scheduler.awaitIdleOr(future::isDone);
    while (!future.isDone()) {
      if (!scheduler.runNext()) {
        throw new AssertionError(
            "the program waits for something that the clock can't wake up, like an external future");
      }
      scheduler.awaitIdleOr(future::isDone);
    }
    try {
      return future.get();
    } catch (ExecutionException e) {
      throw TestClock.<RuntimeException>sneakyThrow(e.getCause() != null ? e.getCause() : e);
    }
  }

  /**
   * Starts a program that doesn't need a context, see {@link #evalAsync(Program, Object)}.
   *
   * @param program the program to evaluate
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return the future of the result
   */
  public <S, E, T> Future<Result<E, T>> evalAsync(Program<S, E, T> program) {
    return evalAsync(program, null);
  }

  /**
   * Starts the program, like {@link Program#evalAsync(Object)}, but with this clock. Its delays only
   * expire when the clock is moved with {@link #advance(Delay)}.
   *
   * <p>Like there, {@link Future#cancel(boolean)} waits for the finalizers of the program. If one of
   * them has a delay, it blocks forever the thread that has to move the clock: cancel it from
   * another thread, or inside a program with {@link Fiber#cancel()}.
   *
   * @param program the program to evaluate
   * @param state the context of the program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return the future of the result
   */
  public <S, E, T> Future<Result<E, T>> evalAsync(Program<S, E, T> program, @Nullable S state) {
    requireNonNull(program);
    return ScopedValue.where(Scheduler.CURRENT, scheduler).call(() -> program.evalAsync(state));
  }

  /**
   * Moves the clock forward, stopping at each delay that expires. It returns when all the programs
   * are idle again.
   *
   * @param delay how much to move the clock
   * @throws InterruptedException if the current thread is interrupted while it waits
   * @throws AssertionError if a program works for more than 5 seconds of real time without waiting
   */
  public void advance(Delay delay) throws InterruptedException {
    scheduler.advance(requireNonNull(delay));
  }

  /**
   * Waits until all the programs are idle, without moving the clock.
   *
   * @throws InterruptedException if the current thread is interrupted while it waits
   * @throws AssertionError if a program works for more than 5 seconds of real time without waiting
   */
  public void awaitIdle() throws InterruptedException {
    scheduler.awaitIdle();
  }

  /**
   * Returns the number of delays and timeouts that haven't expired yet.
   *
   * @return the number of pending delays
   */
  public int pendingDelays() {
    return scheduler.pendingTimers();
  }

  /**
   * Creates an executor that runs a limited number of programs at the same time, to test programs
   * that use a bounded one. It doesn't need to be closed.
   *
   * <p>Use it only with the programs of this clock: for another one, it's like any other executor.
   *
   * @param threads the maximum number of programs running at the same time
   * @return a new executor
   * @throws IllegalArgumentException if {@code threads} isn't positive
   */
  public Executor executor(int threads) {
    return new VirtualScheduler.BoundedExecutor(scheduler, threads);
  }

  /**
   * The time of the clock in milliseconds, see {@link #now()}.
   */
  @Override
  public long currentTime() {
    return now().toEpochMilli();
  }

  /**
   * The time since the clock was created, in nanoseconds.
   */
  @Override
  public long nanoTime() {
    return scheduler.nanoTime();
  }

  /**
   * The time of the clock: the initial one plus the time it has moved.
   */
  @Override
  public Instant now() {
    return start.plus(Duration.ofNanos(nanoTime()));
  }

  // the compiler doesn't know that it's a checked exception, but the type of the program doesn't
  // declare it either
  @SuppressWarnings("unchecked")
  private static <X extends Throwable> RuntimeException sneakyThrow(Throwable error) throws X {
    throw (X) error;
  }

  // visible for testing
  Scheduler scheduler() {
    return scheduler;
  }
}
