/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Fatal.sneakyThrow;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

import org.jspecify.annotations.Nullable;

/**
 * A clock that only moves when the test advances it, so delays and timeouts don't wait.
 *
 * <p>It moves from one timer to the next, and only when all the programs are idle: each one has
 * finished, or waits for a delay or for another program. So a program sees the time at which its
 * delay expires, and everything it does then happens before the next timer.
 *
 * <p>A program that waits for something external, like a future completed by another library, looks
 * idle too, so the clock doesn't wait for it.
 *
 * <p>With an executor other than the default one, a program can be queued behind another that waits
 * for the clock to move, and there is no way to know if it's about to start. The clock gives it 50
 * milliseconds of real time, and then moves. So if the executor takes longer to start a program
 * that it could run, like in a very busy machine, the clock can move too early.
 */
final class TestClock implements Scheduler {

  private static final long MAX_WAIT = TimeUnit.SECONDS.toNanos(5);
  // how long a program has to be queued behind a waiting one to consider that it can't start
  private static final long QUEUED_WAIT = TimeUnit.MILLISECONDS.toNanos(50);

  private final ReentrantLock lock = new ReentrantLock();
  private final Condition changed = lock.newCondition();
  // by time, and then in the order they were created
  private final TreeSet<Entry> timers = new TreeSet<>(
      Comparator.comparingLong(Entry::time).thenComparingLong(Entry::id));
  // the threads that run programs of this clock, each one with the kind of its executor
  private final Map<Thread, Pool> threads = new HashMap<>();
  // the default executor always has a thread for a new program. Any other one could be bounded, and
  // there is no way to know, so a program queued in it may need the thread of one that is waiting.
  // Those are counted together: two of them can share their threads, like one that wraps another
  private final Pool defaultPool = new Pool();
  private final Pool customPool = new Pool();
  private int running;
  private long changes;
  private long now;
  private long nextId;

  /**
   * Evaluates the program, moving the clock each time all the programs are idle, until it ends. If
   * the program throws an exception, it throws the same one.
   */
  <S, E, T> Result<E, T> run(Program<S, E, T> program) throws Exception {
    var future = eval(program);
    awaitIdle();
    while (!future.isDone()) {
      if (!runNext(Long.MAX_VALUE)) {
        throw new AssertionError("the program waits for something that never happens");
      }
      awaitIdle();
    }
    try {
      return future.get();
    } catch (ExecutionException e) {
      return sneakyThrow(e.getCause() != null ? e.getCause() : e);
    }
  }

  /**
   * Evaluates the program in another thread, with this clock.
   */
  <S, E, T> CompletableFuture<Result<E, T>> eval(Program<S, E, T> program) {
    var future = new CompletableFuture<Result<E, T>>();
    execute(Concurrent.DEFAULT_EXECUTOR, () -> {
      try {
        future.complete(ScopedValue.where(CURRENT, this).call(() -> program.eval()));
      } catch (Throwable error) {
        future.completeExceptionally(error);
      }
    });
    return future;
  }

  /**
   * Moves the clock forward, stopping at each timer that expires. It returns when all the programs
   * are idle again.
   */
  void advance(Delay delay) throws InterruptedException {
    var target = nanoTime() + delay.nanos();
    do {
      awaitIdle();
    } while (runNext(target));
    lock.lock();
    try {
      now = target;
    } finally {
      lock.unlock();
    }
  }

  /**
   * Waits until no program can go on without moving the clock.
   */
  void awaitIdle() throws InterruptedException {
    lock.lock();
    try {
      var start = System.nanoTime();
      while (!isIdle()) {
        var remaining = MAX_WAIT - (System.nanoTime() - start);
        if (remaining <= 0) {
          throw new AssertionError("the programs are still running: " + threads.keySet());
        }
        if (running == 0 && defaultPool.queued == 0 && customPool.waiting > 0) {
          // there is no way to know if a queued program is about to start, or if it needs the
          // thread of one that is waiting
          var before = changes;
          if (changed.awaitNanos(QUEUED_WAIT) <= 0 && before == changes) {
            return;
          }
        } else {
          var _ = changed.awaitNanos(remaining);
        }
      }
    } finally {
      lock.unlock();
    }
  }

  int pendingTimers() {
    lock.lock();
    try {
      return timers.size();
    } finally {
      lock.unlock();
    }
  }

  @Override
  public Scheduled schedule(Delay delay, Runnable action) {
    lock.lock();
    try {
      var entry = new Entry(now + delay.nanos(), nextId++, action);
      timers.add(entry);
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

  @Override
  public <T> T join(CompletableFuture<T> future) {
    var pool = currentPool();
    if (pool == null || future.isDone()) {
      return future.join();
    }
    // the thread that completes the future counts this one as running before it wakes it up, while
    // it's still running itself, so the clock never sees both as idle
    var resumed = future.handle((_, _) -> {
      update(() -> {
        running++;
        pool.waiting--;
      });
      return Unit.unit();
    });
    update(() -> {
      running--;
      pool.waiting++;
    });
    var _ = resumed.join();
    return future.join();
  }

  @Override
  public void execute(Executor executor, Runnable task) {
    var pool = enqueue(executor);
    try {
      executor.execute(() -> run(pool, task));
    } catch (Throwable error) {
      update(() -> pool.queued--);
      throw error;
    }
  }

  private void run(Pool pool, Runnable task) {
    var thread = Thread.currentThread();
    // already counted if the executor runs the task in the thread that calls it
    var nested = currentPool() != null;
    update(() -> {
      pool.queued--;
      if (!nested) {
        threads.put(thread, pool);
        running++;
      }
    });
    try {
      task.run();
    } finally {
      if (!nested) {
        update(() -> {
          threads.remove(thread);
          running--;
        });
      }
    }
  }

  private boolean isIdle() {
    return running == 0 && defaultPool.queued == 0 && customPool.queued == 0;
  }

  @SuppressWarnings("ReferenceEquality")
  private Pool enqueue(Executor executor) {
    lock.lock();
    try {
      var pool = executor == Concurrent.DEFAULT_EXECUTOR ? defaultPool : customPool;
      pool.queued++;
      changes++;
      return pool;
    } finally {
      lock.unlock();
    }
  }

  private @Nullable Pool currentPool() {
    lock.lock();
    try {
      return threads.get(Thread.currentThread());
    } finally {
      lock.unlock();
    }
  }

  private void update(Runnable change) {
    lock.lock();
    try {
      change.run();
      changes++;
      changed.signalAll();
    } finally {
      lock.unlock();
    }
  }

  // moves the clock to the next timer and runs it, unless it expires after the limit
  private boolean runNext(long limit) {
    Entry entry;
    lock.lock();
    try {
      if (timers.isEmpty() || timers.first().time() > limit) {
        return false;
      }
      entry = timers.removeFirst();
      now = entry.time();
    } finally {
      lock.unlock();
    }
    // without the lock: it runs code of the library
    entry.action().run();
    return true;
  }

  private void remove(Entry entry) {
    lock.lock();
    try {
      timers.remove(entry);
    } finally {
      lock.unlock();
    }
  }

  private record Entry(long time, long id, Runnable action) {}

  // the programs that haven't started yet, and the ones that keep a thread waiting
  private static final class Pool {
    private int queued;
    private int waiting;
  }
}
