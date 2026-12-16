/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import java.util.Comparator;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

import org.jspecify.annotations.Nullable;

/**
 * A clock that only moves when the test advances it, so delays and timeouts don't wait.
 *
 * <p>The programs run concurrently with the test, so wait with {@link #awaitTimers(int)} until
 * they have started their delays before advancing the clock: a delay started later counts from the
 * new time.
 *
 * <p>{@link #advance(Delay)} wakes up the programs, but doesn't wait for them. If the test depends
 * on what one of them does before the next one wakes up, it has to wait for that itself.
 */
final class TestClock implements Scheduler {

  private static final long MAX_WAIT_SECONDS = 5;

  private final ReentrantLock lock = new ReentrantLock();
  private final Condition changed = lock.newCondition();
  // by time, and then in the order they were created
  private final TreeSet<Entry> timers = new TreeSet<>(
      Comparator.comparingLong(Entry::time).thenComparingLong(Entry::id));
  private long now;
  private long nextId;

  /**
   * Evaluates the program in another thread, with this clock.
   */
  <S, E, T> CompletableFuture<Result<E, T>> eval(Program<S, E, T> program) {
    var future = new CompletableFuture<Result<E, T>>();
    Thread.startVirtualThread(() -> {
      try {
        future.complete(ScopedValue.where(CURRENT, this).call(() -> program.eval()));
      } catch (Throwable error) {
        future.completeExceptionally(error);
      }
    });
    return future;
  }

  /**
   * Waits until there are exactly the given number of delays and timeouts pending.
   */
  void awaitTimers(int count) throws InterruptedException {
    lock.lock();
    try {
      var remaining = TimeUnit.SECONDS.toNanos(MAX_WAIT_SECONDS);
      while (timers.size() != count) {
        if (remaining <= 0) {
          throw new AssertionError("expected " + count + " timers but there are " + timers.size());
        }
        remaining = changed.awaitNanos(remaining);
      }
    } finally {
      lock.unlock();
    }
  }

  /**
   * Moves the clock forward, and runs the timers that expire, in order.
   */
  void advance(Delay delay) {
    lock.lock();
    try {
      now += delay.nanos();
    } finally {
      lock.unlock();
    }
    for (var entry = pollExpired(); entry != null; entry = pollExpired()) {
      // without the lock: it runs code of the library
      entry.action().run();
    }
  }

  @Override
  public Scheduled schedule(Delay delay, Runnable action) {
    lock.lock();
    try {
      var entry = new Entry(now + delay.nanos(), nextId++, action);
      timers.add(entry);
      changed.signalAll();
      return () -> remove(entry);
    } finally {
      lock.unlock();
    }
  }

  @Override
  public long nanoTime() {
    lock.lock();
    try {
      return now;
    } finally {
      lock.unlock();
    }
  }

  private @Nullable Entry pollExpired() {
    lock.lock();
    try {
      if (timers.isEmpty() || timers.first().time() > now) {
        return null;
      }
      changed.signalAll();
      return timers.pollFirst();
    } finally {
      lock.unlock();
    }
  }

  private void remove(Entry entry) {
    lock.lock();
    try {
      timers.remove(entry);
      changed.signalAll();
    } finally {
      lock.unlock();
    }
  }

  private record Entry(long time, long id, Runnable action) {}
}
