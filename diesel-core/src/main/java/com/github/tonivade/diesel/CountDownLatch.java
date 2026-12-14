/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.branch;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Program.supply;
import static com.github.tonivade.diesel.Program.uncancelable;
import static com.github.tonivade.diesel.Program.unit;
import static com.github.tonivade.diesel.Tuple2.tuple;

/**
 * A synchronization aid that allows one or more programs to wait until
 * a set of operations being performed in other programs completes.
 *
 * <p>A latch is initialized with a count. Each call to {@link #countDown()} decreases the count,
 * and programs waiting in {@link #await()} are released when it reaches zero. The count never
 * increases, so a latch can be used only once.
 *
 * <p>A program waiting in {@link #await()} can be cancelled, for example by a {@code timeout} or
 * a {@code race}, without affecting the latch or other programs waiting on it. A program waiting
 * in an uncancelable region can't be cancelled, so it waits indefinitely if the count never
 * reaches zero.
 *
 * <p>The state and error types are parameters of each operation rather than of the latch itself.
 * Java infers them from where the program is used, but a chained call such as
 * {@code latch.await().map(...)} infers them as {@code Object}. Pass the program to a
 * {@link Combine} helper instead, such as {@code pipe(latch.await(), value -> ...)}, or provide
 * the types explicitly, such as {@code latch.<Void, String>await().map(...)}.
 */
public final class CountDownLatch {

  private final Ref<Integer> count;
  private final Deferred<Unit> done;

  private CountDownLatch(int count) {
    this.count = Ref.of(count);
    this.done = Deferred.create();
  }

  /**
   * Creates a latch with the given count.
   *
   * @param count the initial count, which must be non-negative
   * @return a new latch
   * @throws IllegalArgumentException if count is negative
   */
  public static CountDownLatch of(int count) {
    if (count < 0) {
      throw new IllegalArgumentException("count must be non-negative");
    }
    return new CountDownLatch(count);
  }

  /**
   * Creates a program that allocates a new latch each time it is evaluated.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param count the initial count, which must be non-negative
   * @return a program that creates a fresh latch when evaluated
   * @throws IllegalArgumentException if count is negative when the program is evaluated
   */
  public static <S, E> Program<S, E, CountDownLatch> make(int count) {
    return supply(() -> of(count));
  }

  /**
   * Waits until the count reaches zero.
   *
   * <p>If the count is already zero, the program completes immediately when evaluated.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a program that waits until the count reaches zero
   */
  public <S, E> Program<S, E, Unit> await() {
    return pipe(
        count.get(),
        current -> current == 0 ? unit() : done.get());
  }

  /**
   * Decreases the count if it is greater than zero.
   *
   * <p>Once the count reaches zero, all waiting programs are released. Further calls have no
   * effect. The decrement and notification are performed uncancelably, so cancellation cannot
   * leave the count at zero without releasing the waiters.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a program that decrements the count, if it is greater than zero
   */
  public <S, E> Program<S, E, Unit> countDown() {
    // uncancelable: once the count reaches zero, the waiters must be woken up
    return uncancelable(_ -> pipe(
        count.modify(current -> current > 0
            ? tuple(current == 1, current - 1)
            : tuple(false, 0)),
        branch(
            () -> done.<S, E>complete(Unit.unit()).discard(),
            Program::unit)));
  }

  /**
   * Returns the current count.
   *
   * <p>The returned value is a snapshot and may become outdated immediately after it is read.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a program that returns the current count
   */
  public <S, E> Program<S, E, Integer> getCount() {
    return count.get();
  }

  // visible for testing
  int waiting() {
    return done.waiting();
  }

  /**
   * Returns a string representation containing the current count.
   *
   * @return a string representation of this latch
   */
  @Override
  public String toString() {
    // read right away: evaluating a program here would fail if the caller has been cancelled
    return "CountDownLatch[count=%s]".formatted(count.current());
  }
}
