/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.internal;

import com.github.tonivade.diesel.Delay;
import com.github.tonivade.diesel.Program;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * The source of time of a program: runs the timers of {@link Program#sleep(Delay)} and
 * {@code timeout}, and measures the time of {@link Program#timed()}.
 *
 * <p>It's {@link DelayScheduler}, with real time, unless the evaluation binds another one to
 * {@link #CURRENT}, like the tests do. The programs forked by an evaluation inherit it, also the
 * daemon ones.
 */
public interface Scheduler {

  /**
   * The executor of the programs when no other one is given. It has a thread for each program.
   */
  Executor DEFAULT_EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

  ScopedValue<Scheduler> CURRENT = ScopedValue.newInstance();

  static Scheduler current() {
    return CURRENT.orElse(DelayScheduler.INSTANCE);
  }

  /**
   * Runs the action once the delay expires, unless the timer is cancelled before.
   */
  Scheduled schedule(Delay delay, Runnable action);

  /**
   * A monotonic time in nanoseconds, like {@link System#nanoTime()}.
   */
  long nanoTime();

  /**
   * Waits for the future. The library waits here, and not directly on the future, so a virtual
   * clock can know which programs are waiting.
   */
  default <T> T join(CompletableFuture<T> future) {
    return future.join();
  }

  /**
   * Runs the task in the executor. Like {@link #join}, it lets a virtual clock know which programs
   * are running.
   */
  default void execute(Executor executor, Runnable task) {
    executor.execute(task);
  }

  @FunctionalInterface
  interface Scheduled {
    void cancel();
  }
}
