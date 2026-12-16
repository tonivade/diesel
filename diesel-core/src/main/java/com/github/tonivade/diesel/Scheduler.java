/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

/**
 * The source of time of a program: runs the timers of {@link Program#sleep(Delay)} and
 * {@code timeout}, and measures the time of {@link Program#timed()}.
 *
 * <p>It's {@link DelayScheduler}, with real time, unless the evaluation binds another one to
 * {@link #CURRENT}, like the tests do. The programs forked by an evaluation inherit it, also the
 * daemon ones.
 */
interface Scheduler {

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

  @FunctionalInterface
  interface Scheduled {
    void cancel();
  }
}
