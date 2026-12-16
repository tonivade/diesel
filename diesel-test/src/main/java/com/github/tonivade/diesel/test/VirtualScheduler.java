/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.test;

import static java.util.Objects.requireNonNull;

import com.github.tonivade.diesel.Delay;
import com.github.tonivade.diesel.Unit;
import com.github.tonivade.diesel.internal.Scheduler;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;

import org.jspecify.annotations.Nullable;

/**
 * The scheduler of {@link TestClock}. It counts the programs that are running, so it knows when all
 * of them are waiting and the time can move.
 */
final class VirtualScheduler implements Scheduler {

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
   * Moves the clock to the next timer and runs it, returns false if there isn't any.
   */
  boolean runNext() {
    return runNext(Long.MAX_VALUE);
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
    awaitIdleOr(() -> false);
  }

  /**
   * Like {@link #awaitIdle()}, but it also returns once the condition is true. It's checked each
   * time a program starts, waits, resumes or ends.
   */
  void awaitIdleOr(BooleanSupplier condition) throws InterruptedException {
    lock.lock();
    try {
      var start = System.nanoTime();
      while (!isIdle() && !condition.getAsBoolean()) {
        var remaining = MAX_WAIT - (System.nanoTime() - start);
        if (remaining <= 0) {
          throw new AssertionError(describeRunning());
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
    if (executor instanceof BoundedExecutor bounded && bounded.isOwnedBy(this)) {
      // it counts its own tasks
      executor.execute(task);
      return;
    }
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
    // not null if the executor runs the task in a thread that is already counted, like the one that
    // calls it. While the task runs, the thread belongs to the pool of the task
    var outer = currentPool();
    update(() -> {
      pool.queued--;
      threads.put(thread, pool);
      if (outer == null) {
        running++;
      }
    });
    try {
      task.run();
    } finally {
      update(() -> {
        if (outer == null) {
          threads.remove(thread);
          running--;
        } else {
          threads.put(thread, outer);
        }
      });
    }
  }

  private String describeRunning() {
    var message = new StringBuilder("the programs are still running after 5 seconds");
    for (var thread : threads.keySet()) {
      message.append("\n").append(thread);
      for (var element : thread.getStackTrace()) {
        message.append("\n\tat ").append(element);
      }
    }
    return message.toString();
  }

  private boolean isIdle() {
    return running == 0 && defaultPool.queued == 0 && customPool.queued == 0;
  }

  @SuppressWarnings("ReferenceEquality")
  private Pool enqueue(Executor executor) {
    lock.lock();
    try {
      var pool = executor == DEFAULT_EXECUTOR ? defaultPool : customPool;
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

  /**
   * An executor with a limited number of threads. The clock knows when it has a free one, so it
   * never has to guess if a queued task is about to start.
   */
  static final class BoundedExecutor implements Executor {

    private final VirtualScheduler scheduler;
    private final int threads;
    private final ReentrantLock lock = new ReentrantLock();
    // the tasks without a thread: the clock doesn't count them, they can't start yet
    private final Queue<Runnable> queue = new ArrayDeque<>();
    private int active;

    BoundedExecutor(VirtualScheduler scheduler, int threads) {
      if (threads <= 0) {
        throw new IllegalArgumentException("threads must be a positive value");
      }
      this.scheduler = scheduler;
      this.threads = threads;
    }

    @SuppressWarnings("ReferenceEquality")
    private boolean isOwnedBy(VirtualScheduler other) {
      return scheduler == other;
    }

    @Override
    public void execute(Runnable task) {
      requireNonNull(task);
      lock.lock();
      try {
        if (active == threads) {
          queue.add(task);
          return;
        }
        active++;
      } finally {
        lock.unlock();
      }
      start(task);
    }

    private void start(Runnable task) {
      // the next task is counted before this one ends, so the clock never sees both as idle
      scheduler.execute(DEFAULT_EXECUTOR, () -> {
        try {
          task.run();
        } finally {
          startNext();
        }
      });
    }

    private void startNext() {
      Runnable next;
      lock.lock();
      try {
        next = queue.poll();
        if (next == null) {
          active--;
        }
      } finally {
        lock.unlock();
      }
      if (next != null) {
        start(next);
      }
    }
  }

  private record Entry(long time, long id, Runnable action) {}

  // the programs that haven't started yet, and the ones that keep a thread waiting
  private static final class Pool {
    private int queued;
    private int waiting;
  }
}
