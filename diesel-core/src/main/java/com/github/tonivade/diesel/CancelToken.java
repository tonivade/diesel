/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import com.github.tonivade.diesel.internal.Scheduler;

import java.io.Serial;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jspecify.annotations.Nullable;

/**
 * Cooperative cancellation signal shared by a running program and the programs it forks.
 *
 * <p>Cancelling a token cancels all its children, so a cancelled program also cancels the
 * programs it has forked.
 */
final class CancelToken {

  /**
   * Token of the program running in the current thread, bound while a forked program runs.
   */
  static final ScopedValue<CancelToken> CURRENT = ScopedValue.newInstance();

  /**
   * Root token that is never cancelled, used by programs evaluated outside of a fork.
   */
  static final CancelToken NONE = new CancelToken(null);

  private static final Registration NOOP = () -> {};

  private final AtomicBoolean cancelled = new AtomicBoolean();
  private final Set<Callback> callbacks = ConcurrentHashMap.newKeySet();
  private final Set<CompletableFuture<?>> forks = ConcurrentHashMap.newKeySet();
  // not final nor volatile: it's written once in newChild, before the token is passed to the
  // executor that runs the forked program, and submitting a task to an executor makes everything
  // done before visible to the task, so detachFromParent always reads the registration
  private Registration parentRegistration = NOOP;
  // only to know which program a token belongs to, see isWithin. Cleared in detachFromParent, so
  // a fiber kept after its program has finished doesn't keep the tokens of its ancestors alive.
  // A token is only detached once its program has finished, and a parent finishes after its
  // forks, so the ancestors of a running program are never cleared
  private volatile @Nullable CancelToken parent;

  private CancelToken(@Nullable CancelToken parent) {
    this.parent = parent;
  }

  /**
   * Creates a token that isn't a child of any other, cancelled only when it's cancelled itself.
   */
  static CancelToken newRoot() {
    return new CancelToken(null);
  }

  static CancelToken current() {
    return CURRENT.orElse(NONE);
  }

  boolean isCancelled() {
    return cancelled.get();
  }

  /**
   * Creates a token that is cancelled when this one is cancelled.
   */
  CancelToken newChild() {
    var child = new CancelToken(this);
    child.parentRegistration = onCancel(child::cancel);
    return child;
  }

  /**
   * Whether this token is the given one or descends from it, that is, whether the program using it
   * is the program using the other one or one of the programs it has forked.
   */
  boolean isWithin(CancelToken other) {
    for (@Nullable CancelToken token = this; token != null; token = token.parent) {
      if (token == other) {
        return true;
      }
    }
    return false;
  }

  /**
   * Stops listening to the parent token, call it once the program using this token has finished.
   */
  void detachFromParent() {
    parentRegistration.remove();
    parent = null;
  }

  /**
   * Keeps track of a program forked by the program using this token until it completes.
   */
  // futures are compared by identity, which is what is needed to track each fork
  @SuppressWarnings("CollectionUndefinedEquality")
  void trackFork(CompletableFuture<?> fork) {
    if (this == NONE) {
      // never cancelled, so there is never anything to wait for
      return;
    }
    forks.add(fork);
    var _ = fork.whenComplete((_, _) -> forks.remove(fork));
  }

  /**
   * Waits until all the tracked forks have completed, so a cancelled program finishes only after
   * the programs it forked have stopped and run their finalizers.
   */
  void awaitForks(Scheduler scheduler) {
    while (!forks.isEmpty()) {
      // the forks are expected to complete exceptionally, they have been cancelled
      var _ = scheduler.join(
          CompletableFuture.allOf(forks.toArray(new CompletableFuture<?>[0])).handle((_, _) -> Unit.unit()));
      // the forks remove themselves when they complete, but that can happen after join returns,
      // so remove them here too, or the loop would wait again on forks that are already done
      forks.removeIf(CompletableFuture::isDone);
    }
  }

  // visible for testing
  int forkCount() {
    return forks.size();
  }

  // visible for testing
  int callbackCount() {
    return callbacks.size();
  }

  /**
   * Registers an action to run when the token is cancelled, it runs immediately if the token is
   * already cancelled.
   */
  Registration onCancel(Runnable action) {
    if (this == NONE) {
      return NOOP;
    }
    var callback = new Callback(action);
    callbacks.add(callback);
    if (cancelled.get()) {
      // cancelled while registering: run it here unless cancel() already did
      callback.runOnce(callbacks);
    }
    return () -> callbacks.remove(callback);
  }

  void cancel() {
    if (this != NONE && cancelled.compareAndSet(false, true)) {
      for (var callback : callbacks) {
        callback.runOnce(callbacks);
      }
    }
  }

  /**
   * Handle to stop listening to a token.
   */
  interface Registration {
    void remove();
  }

  /**
   * Signal used by the interpreter to unwind a cancelled program, unlike other exceptions it can't
   * be caught by {@link Program#catchAll(java.util.function.Function)}.
   *
   * <p>It records the token whose cancellation it signals, so the cancellation of a program can be
   * told apart from the cancellation of a fiber it joins, even when both happen at the same time.
   */
  static final class CancelledException extends CancellationException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final transient CancelToken token;

    CancelledException(CancelToken token) {
      super("program cancelled");
      this.token = token;
    }

    /** Whether it signals the cancellation of the given token. */
    boolean isFrom(CancelToken other) {
      return token == other;
    }
  }

  private static final class Callback {

    private final Runnable action;

    private Callback(Runnable action) {
      this.action = action;
    }

    private void runOnce(Set<Callback> callbacks) {
      // removing it first guarantees the action runs only once
      if (callbacks.remove(this)) {
        action.run();
      }
    }
  }
}
