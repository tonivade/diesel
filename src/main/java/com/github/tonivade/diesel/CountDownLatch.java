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
   * @param count the initial count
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
   */
  public static <S, E> Program<S, E, CountDownLatch> make(int count) {
    return supply(() -> of(count));
  }

  /**
   * Waits until the count reaches zero.
   */
  public <S, E> Program<S, E, Unit> await() {
    return pipe(
        count.get(),
        current -> current == 0 ? unit() : done.get());
  }

  /**
   * Decreases the count if it is greater than zero.
   *
   * Once the count reaches zero, all waiting programs are released.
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
   */
  public <S, E> Program<S, E, Integer> getCount() {
    return count.get();
  }

  // visible for testing
  int waiting() {
    return done.waiting();
  }

  @Override
  public String toString() {
    return "CountDownLatch[count=%s]".formatted(getCount().evalOrElseThrow());
  }
}
