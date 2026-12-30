/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.internal;

import com.github.tonivade.diesel.Delay;

import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The default {@link Scheduler}, with real time.
 *
 * <p>Unlike {@link java.util.concurrent.CompletableFuture#delayedExecutor}, it returns a handle to
 * cancel a delay, and a cancelled delay is removed right away, so a cancelled sleep doesn't stay
 * scheduled until its delay expires.
 */
public final class DelayScheduler implements Scheduler {

  public static final DelayScheduler INSTANCE = new DelayScheduler();

  private static final ScheduledThreadPoolExecutor SCHEDULER = create();

  private DelayScheduler() {}

  @Override
  public Scheduled schedule(Delay delay, Runnable action) {
    var future = SCHEDULER.schedule(action, delay.nanos(), TimeUnit.NANOSECONDS);
    return () -> future.cancel(false);
  }

  @Override
  public long nanoTime() {
    return System.nanoTime();
  }

  private static ScheduledThreadPoolExecutor create() {
    // a daemon thread, like the scheduler of delayedExecutor, that doesn't inherit anything from
    // whichever thread creates it: it lives as long as the JVM
    var factory = Thread.ofPlatform()
        .daemon()
        .name("diesel-delay-scheduler")
        .inheritInheritableThreadLocals(false)
        .factory();
    var scheduler = new ScheduledThreadPoolExecutor(1, runnable -> {
      var thread = factory.newThread(runnable);
      thread.setContextClassLoader(DelayScheduler.class.getClassLoader());
      return thread;
    });
    scheduler.setRemoveOnCancelPolicy(true);
    return scheduler;
  }
}
