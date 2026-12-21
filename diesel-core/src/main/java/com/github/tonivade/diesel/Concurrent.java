/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Combine.zip;
import static com.github.tonivade.diesel.Program.evalAll;
import static com.github.tonivade.diesel.Program.raise;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.suspend;
import static com.github.tonivade.diesel.Program.task;
import static com.github.tonivade.diesel.Program.unit;
import static java.util.Objects.requireNonNull;
import static java.util.function.Function.identity;

import com.github.tonivade.diesel.internal.Scheduler;

import com.github.tonivade.diesel.function.Finisher2;
import com.github.tonivade.diesel.function.Finisher3;
import com.github.tonivade.diesel.function.Finisher4;
import com.github.tonivade.diesel.function.Finisher5;
import com.github.tonivade.diesel.function.Finisher6;
import com.github.tonivade.diesel.function.Finisher7;
import com.github.tonivade.diesel.function.Finisher8;
import com.github.tonivade.diesel.function.Finisher9;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Function;

import org.pcollections.PVector;
import org.pcollections.TreePVector;

/**
 * Concurrent combinators to execute {@link Program}s in parallel.
 */
public final class Concurrent {

  static final Executor DEFAULT_EXECUTOR = Scheduler.DEFAULT_EXECUTOR;

  private Concurrent() {}

  /**
   * Forks the program to be executed asynchronously in a virtual thread.
   *
   * @param program the original program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the forked computation
   * @see Program#fork()
   */
  public static <S, E, T> Program<S, E, Fiber<E, T>> fork(Program<S, E, T> program) {
    return program.fork();
  }

  /**
   * Forks the program to be executed asynchronously in a virtual thread.
   *
   * @param program the original program
   * @param executor the executor used to execute the program asynchronously
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the forked computation
   * @see Program#fork()
   */
  public static <S, E, T> Program<S, E, Fiber<E, T>> fork(Program<S, E, T> program, Executor executor) {
    return program.fork(executor);
  }

  /**
   * Forks the program to be executed asynchronously in a virtual thread, not as a child of the
   * program that forks it.
   *
   * @param program the original program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the forked computation
   * @see Program#forkDaemon()
   */
  public static <S, E, T> Program<S, E, Fiber<E, T>> forkDaemon(Program<S, E, T> program) {
    return program.forkDaemon();
  }

  /**
   * Forks the program to be executed asynchronously using the provided executor, not as a child of
   * the program that forks it.
   *
   * @param program the original program
   * @param executor the executor used to execute the program asynchronously
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the forked computation
   * @see Program#forkDaemon(Executor)
   */
  public static <S, E, T> Program<S, E, Fiber<E, T>> forkDaemon(Program<S, E, T> program, Executor executor) {
    return program.forkDaemon(executor);
  }

  /**
   * Creates a new program that represents an either of two programs executed in parallel using virtual threads.
   *
   * <p>First without error/exception wins. The other program is cancelled, and the resulting
   * program completes once it has stopped and run its finalizers.
   *
   * @param p1 the first program
   * @param p2 the second program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result of the first program
   * @param <U> the type of the result of the second program
   * @return a new program representing an either of the two programs
   */
  public static <S, E, T, U> Program<S, E, Either<T, U>> either(Program<S, E, T> p1, Program<S, E, U> p2) {
    return either(p1, p2, DEFAULT_EXECUTOR);
  }

  /**
   * Creates a new program that represents an either of two programs executed in parallel using the provided executor.
   *
   * <p>First without error/exception wins. The other program is cancelled, and the resulting
   * program completes once it has stopped and run its finalizers.
   *
   * @param p1 the first program
   * @param p2 the second program
   * @param executor the executor used to execute the programs in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result of the first program
   * @param <U> the type of the result of the second program
   * @return a new program representing a race of the two programs
   */
  public static <S, E, T, U> Program<S, E, Either<T, U>> either(
      Program<S, E, T> p1, Program<S, E, U> p2, Executor executor) {
    return zip(p1.fork(executor), p2.fork(executor), Fiber::<S, E, T, U>either)
        .flatMap(identity());
  }

  /**
   * Creates a new program that represents an race of two programs executed in parallel using virtual threads.
   *
   * <p>First to finish wins. The other program is cancelled, and the resulting program completes
   * once it has stopped and run its finalizers.
   *
   * @param p1 the first program
   * @param p2 the second program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result of the first program
   * @param <U> the type of the result of the second program
   * @return a new program representing a race of the two programs
   */
  public static <S, E, T, U> Program<S, E, Either<T, U>> race(Program<S, E, T> p1, Program<S, E, U> p2) {
    return race(p1, p2, DEFAULT_EXECUTOR);
  }

  /**
   * Creates a new program that represents an race of two programs executed in parallel using the provided executor.
   *
   * <p>First to finish wins. The other program is cancelled, and the resulting program completes
   * once it has stopped and run its finalizers.
   *
   * @param p1 the first program
   * @param p2 the second program
   * @param executor the executor used to execute the programs in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result of the first program
   * @param <U> the type of the result of the second program
   * @return a new program representing an either of the two programs
   */
  public static <S, E, T, U> Program<S, E, Either<T, U>> race(
      Program<S, E, T> p1, Program<S, E, U> p2, Executor executor) {
    return zip(p1.fork(executor), p2.fork(executor), Fiber::<S, E, T, U>race)
        .flatMap(identity());
  }

  /**
   * Executes all the given programs in parallel using virtual threads and ignores all their results.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the parallel computation
   */
  @SafeVarargs
  @SuppressWarnings("varargs")
  public static <S, E, T> Program<S, E, Unit> parAll(Program<S, E, T>... programs) {
    return parAll(DEFAULT_EXECUTOR, programs);
  }

  /**
   * Executes all the given programs in parallel using the provided executor.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param executor the executor used to execute the programs in parallel
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a new program representing the parallel computation
   */
  @SafeVarargs
  @SuppressWarnings("varargs")
  public static <S, E> Program<S, E, Unit> parAll(Executor executor, Program<S, E, ?>... programs) {
    return parAll(executor, List.of(programs));
  }

  /**
   * Executes all the given programs in parallel using virtual threads and ignores all their results.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a new program representing the parallel computation
   */
  public static <S, E> Program<S, E, Unit> parAll(Collection<? extends Program<S, E, ?>> programs) {
    return parAll(DEFAULT_EXECUTOR, programs);
  }

  /**
   * Executes all the given programs in parallel using the provided executor.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param executor the executor used to execute the programs in parallel
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a new program representing the parallel computation
   */
  public static <S, E> Program<S, E, Unit> parAll(Executor executor, Collection<? extends Program<S, E, ?>> programs) {
    if (programs.isEmpty()) {
      return unit();
    }

    return forkAllAndThen(executor, programs, Fiber::all);
  }

  /**
   * Executes all the given programs in parallel using virtual threads and returns the
   * result of the first one that finishes successfully.
   *
   * <p>
   * Programs that fail, with an error or an exception, are ignored as long as there are other
   * programs still running. When a program succeeds the remaining programs are cancelled, and the
   * resulting program completes once they have stopped and run their finalizers. If all
   * the programs fail, the resulting program fails with the last error to happen in time.
   *
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the first successful computation
   */
  @SafeVarargs
  @SuppressWarnings("varargs")
  public static <S, E, T> Program<S, E, T> parAny(Program<S, E, T>... programs) {
    return parAny(List.of(programs));
  }

  /**
   * Executes all the given programs in parallel using the provided executor and returns the
   * result of the first one that finishes successfully.
   *
   * <p>
   * Programs that fail, with an error or an exception, are ignored as long as there are other
   * programs still running. When a program succeeds the remaining programs are cancelled, and the
   * resulting program completes once they have stopped and run their finalizers. If all
   * the programs fail, the resulting program fails with the last error to happen in time.
   *
   * @param executor the executor used to execute the programs in parallel
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the first successful computation
   */
  @SafeVarargs
  @SuppressWarnings("varargs")
  public static <S, E, T> Program<S, E, T> parAny(Executor executor, Program<S, E, T>... programs) {
    return parAny(executor, List.of(programs));
  }

  /**
   * Executes all the given programs in parallel using virtual threads and returns the
   * result of the first one that finishes successfully.
   *
   * <p>
   * Programs that fail, with an error or an exception, are ignored as long as there are other
   * programs still running. When a program succeeds the remaining programs are cancelled, and the
   * resulting program completes once they have stopped and run their finalizers. If all
   * the programs fail, the resulting program fails with the last error to happen in time.
   *
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the first successful computation
   * @throws NoSuchElementException when evaluated if no programs are given
   */
  public static <S, E, T> Program<S, E, T> parAny(Collection<? extends Program<S, E, T>> programs) {
    return parAny(DEFAULT_EXECUTOR, programs);
  }

  /**
   * Executes all the given programs in parallel using the provided executor and returns the
   * result of the first one that finishes successfully.
   *
   * <p>
   * Programs that fail, with an error or an exception, are ignored as long as there are other
   * programs still running. When a program succeeds the remaining programs are cancelled, and the
   * resulting program completes once they have stopped and run their finalizers. If all
   * the programs fail, the resulting program fails with the last error to happen in time.
   *
   * @param executor the executor used to execute the programs in parallel
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the first successful computation
   * @throws NoSuchElementException when evaluated if no programs are given
   */
  public static <S, E, T> Program<S, E, T> parAny(Executor executor, Collection<? extends Program<S, E, T>> programs) {
    if (programs.isEmpty()) {
      return raise(NoSuchElementException::new);
    }

    return forkAllAndThen(executor, programs, Fiber::any);
  }

  /**
   * Executes a collection of programs in parallel using virtual threads and sequences
   * their results into a single program containing a collection of success values.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the parallel computation with sequenced results
   */
  @SafeVarargs
  @SuppressWarnings("varargs")
  public static <S, E, T> Program<S, E, Collection<T>> parSequence(Program<S, E, T>... programs) {
    return parSequence(DEFAULT_EXECUTOR, programs);
  }

  /**
   * Executes a collection of programs in parallel using the provided executor
   * and sequences their results into a single program containing a collection of success values.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param executor the executor used to execute the programs in parallel
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the parallel computation with sequenced results
   */
  @SafeVarargs
  @SuppressWarnings("varargs")
  public static <S, E, T> Program<S, E, Collection<T>> parSequence(Executor executor, Program<S, E, T>... programs) {
    return parSequence(executor, List.of(programs));
  }

  /**
   * Executes a collection of programs in parallel using virtual threads and sequences
   * their results into a single program containing a collection of success values.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the parallel computation with sequenced results
   */
  public static <S, E, T> Program<S, E, Collection<T>> parSequence(Collection<? extends Program<S, E, T>> programs) {
    return parSequence(DEFAULT_EXECUTOR, programs);
  }

  /**
   * Executes a collection of programs in parallel using the provided executor
   * and sequences their results into a single program containing a collection of success values.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param executor the executor used to execute the programs in parallel
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the parallel computation with sequenced results
   */
  public static <S, E, T> Program<S, E, Collection<T>> parSequence(
      Executor executor, Collection<? extends Program<S, E, T>> programs) {
    // one worker for each program, all of them at the same time
    return parTraverse(executor, identity(), programs);
  }

  /**
   * Applies the function to each value and executes the resulting programs in parallel using
   * virtual threads, but no more than {@code n} at the same time, and sequences their results
   * into a single program containing a collection of success values, in the order of the values.
   *
   * <p>Like {@link #parSequence(Collection)}, but with bounded parallelism, so calling a service
   * for every element of a large collection doesn't make all the calls at once. The programs are
   * started in the order of the values: each one starts when one of the running ones finishes.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled, including the ones still waiting to start, and the resulting program fails with
   * that error. Cancelled programs stop at their next step and run their finalizers, and the
   * resulting program completes once they have stopped.
   *
   * @param n the maximum number of programs executed at the same time, greater than zero
   * @param function the function used to map each value to a program
   * @param values the values to be traversed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the input values
   * @param <R> the type of the result
   * @return a new program representing the parallel computation with sequenced results
   * @throws IllegalArgumentException if {@code n} is not greater than zero
   * @throws NullPointerException if any argument is {@code null}
   */
  public static <S, E, T, R> Program<S, E, Collection<R>> parTraverseN(
      int n, Function<? super T, ? extends Program<S, E, R>> function, Collection<T> values) {
    return parTraverseN(DEFAULT_EXECUTOR, n, function, values);
  }

  /**
   * Like {@link #parTraverseN(int, Function, Collection)}, but the programs are executed using
   * the provided executor.
   *
   * <p>It forks at most {@code n} programs, each one running its share of the values one after
   * another, so it never runs more than {@code n} programs on the executor at the same time. It
   * doesn't limit what else the executor runs, if it's shared.
   *
   * @param executor the executor used to execute the programs in parallel
   * @param n the maximum number of programs executed at the same time, greater than zero
   * @param function the function used to map each value to a program
   * @param values the values to be traversed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the input values
   * @param <R> the type of the result
   * @return a new program representing the parallel computation with sequenced results
   * @throws IllegalArgumentException if {@code n} is not greater than zero
   * @throws NullPointerException if any argument is {@code null}
   */
  public static <S, E, T, R> Program<S, E, Collection<R>> parTraverseN(
      Executor executor, int n, Function<? super T, ? extends Program<S, E, R>> function,
      Collection<T> values) {
    requireNonNull(executor);
    requireNonNull(function);
    requireNonNull(values);
    if (n <= 0) {
      throw new IllegalArgumentException("n must be greater than zero");
    }
    if (values.isEmpty()) {
      return success(TreePVector.empty());
    }

    var inputs = List.copyOf(values);
    // the state is created on each evaluation, so the program can be evaluated more than once
    return suspend(() -> {
      var next = new AtomicInteger();
      var results = new AtomicReferenceArray<R>(inputs.size());
      Program<S, E, Unit> worker = traverseWorker(inputs, function, next, results);
      var workers = Collections.nCopies(Math.min(n, inputs.size()), worker);
      return parAll(executor, workers).map(_ -> resultsOf(results));
    });
  }

  /**
   * Applies the function to each value and executes the resulting programs in parallel using
   * virtual threads, all of them at the same time, and sequences their results into a single
   * program containing a collection of success values, in the order of the values.
   *
   * <p>Like {@link Combine#traverse(Function, Collection)}, but in parallel: the function is also
   * called only when the program runs, for each value when its program starts.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled, and the resulting program fails with that error. Cancelled programs stop at their
   * next step and run their finalizers, and the resulting program completes once they have
   * stopped.
   *
   * @param function the function used to map each value to a program
   * @param values the values to be traversed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the input values
   * @param <R> the type of the result
   * @return a new program representing the parallel computation with sequenced results
   * @throws NullPointerException if any argument is {@code null}
   * @see #parTraverseN(int, Function, Collection)
   */
  public static <S, E, T, R> Program<S, E, Collection<R>> parTraverse(
      Function<? super T, ? extends Program<S, E, R>> function, Collection<T> values) {
    return parTraverse(DEFAULT_EXECUTOR, function, values);
  }

  /**
   * Like {@link #parTraverse(Function, Collection)}, but the programs are executed using the
   * provided executor.
   *
   * @param executor the executor used to execute the programs in parallel
   * @param function the function used to map each value to a program
   * @param values the values to be traversed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the input values
   * @param <R> the type of the result
   * @return a new program representing the parallel computation with sequenced results
   * @throws NullPointerException if any argument is {@code null}
   */
  public static <S, E, T, R> Program<S, E, Collection<R>> parTraverse(
      Executor executor, Function<? super T, ? extends Program<S, E, R>> function,
      Collection<T> values) {
    // one worker for each value, at least one so an empty collection isn't rejected
    return parTraverseN(executor, Math.max(1, values.size()), function, values);
  }

  /**
   * Executes a collection of programs in parallel using virtual threads, but no more than
   * {@code n} at the same time, and sequences their results into a single program containing a
   * collection of success values, in the order of the programs.
   *
   * <p>Like {@link #parSequence(Collection)}, but with bounded parallelism. The programs are
   * started in their order: each one starts when one of the running ones finishes. The execution
   * is fail-fast, see {@link #parTraverseN(int, Function, Collection)}.
   *
   * @param n the maximum number of programs executed at the same time, greater than zero
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the parallel computation with sequenced results
   * @throws IllegalArgumentException if {@code n} is not greater than zero
   * @throws NullPointerException if any argument is {@code null}
   */
  public static <S, E, T> Program<S, E, Collection<T>> parSequenceN(
      int n, Collection<? extends Program<S, E, T>> programs) {
    return parSequenceN(DEFAULT_EXECUTOR, n, programs);
  }

  /**
   * Like {@link #parSequenceN(int, Collection)}, but the programs are executed using the
   * provided executor, never more than {@code n} of them on the executor at the same time.
   *
   * @param executor the executor used to execute the programs in parallel
   * @param n the maximum number of programs executed at the same time, greater than zero
   * @param programs the programs to be executed
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the parallel computation with sequenced results
   * @throws IllegalArgumentException if {@code n} is not greater than zero
   * @throws NullPointerException if any argument is {@code null}
   */
  public static <S, E, T> Program<S, E, Collection<T>> parSequenceN(
      Executor executor, int n, Collection<? extends Program<S, E, T>> programs) {
    return parTraverseN(executor, n, identity(), programs);
  }

  // takes the next value, runs its program and stores the result, until there are no values left
  private static <S, E, T, R> Program<S, E, Unit> traverseWorker(
      List<T> inputs, Function<? super T, ? extends Program<S, E, R>> function,
      AtomicInteger next, AtomicReferenceArray<R> results) {
    return suspend(() -> {
      int index = next.getAndIncrement();
      if (index >= inputs.size()) {
        return unit();
      }
      return pipe(
          function.apply(inputs.get(index)),
          result -> task(() -> results.set(index, result)),
          _ -> traverseWorker(inputs, function, next, results));
    });
  }

  private static <R> Collection<R> resultsOf(AtomicReferenceArray<R> results) {
    PVector<R> list = TreePVector.empty();
    for (int i = 0; i < results.length(); i++) {
      list = list.plus(results.get(i));
    }
    return list;
  }

  // BEGIN GENERATED parZip (generate.py, do not edit)
  /**
   * Executes the given programs in parallel using the provided executor and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param executor the executor used to execute the programs in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Finisher2<T0, T1, R> finisher,
      Executor executor) {
    return zip(
        p0.fork(executor),
        p1.fork(executor),
        (f0, f1) -> Fiber.<S, E, R>joinAll(
            List.of(f0, f1),
            () -> Result.zip(f0.resultNow(), f1.resultNow(), finisher)))
      .flatMap(identity());
  }

  /**
   * Executes the given programs in parallel using the provided executor and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param executor the executor used to execute the programs in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Finisher3<T0, T1, T2, R> finisher,
      Executor executor) {
    return zip(
        p0.fork(executor),
        p1.fork(executor),
        p2.fork(executor),
        (f0, f1, f2) -> Fiber.<S, E, R>joinAll(
            List.of(f0, f1, f2),
            () -> Result.zip(f0.resultNow(), f1.resultNow(), f2.resultNow(), finisher)))
      .flatMap(identity());
  }

  /**
   * Executes the given programs in parallel using the provided executor and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param p3 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param executor the executor used to execute the programs in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <T3> the result type of {@code p3}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, T3, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Finisher4<T0, T1, T2, T3, R> finisher,
      Executor executor) {
    return zip(
        p0.fork(executor),
        p1.fork(executor),
        p2.fork(executor),
        p3.fork(executor),
        (f0, f1, f2, f3) -> Fiber.<S, E, R>joinAll(
            List.of(f0, f1, f2, f3),
            () -> Result.zip(f0.resultNow(), f1.resultNow(), f2.resultNow(), f3.resultNow(), finisher)))
      .flatMap(identity());
  }

  /**
   * Executes the given programs in parallel using the provided executor and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param p3 a program to be executed in parallel
   * @param p4 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param executor the executor used to execute the programs in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <T3> the result type of {@code p3}
   * @param <T4> the result type of {@code p4}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, T3, T4, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Finisher5<T0, T1, T2, T3, T4, R> finisher,
      Executor executor) {
    return zip(
        p0.fork(executor),
        p1.fork(executor),
        p2.fork(executor),
        p3.fork(executor),
        p4.fork(executor),
        (f0, f1, f2, f3, f4) -> Fiber.<S, E, R>joinAll(
            List.of(f0, f1, f2, f3, f4),
            () -> Result.zip(f0.resultNow(), f1.resultNow(), f2.resultNow(), f3.resultNow(), f4.resultNow(), finisher)))
      .flatMap(identity());
  }

  /**
   * Executes the given programs in parallel using the provided executor and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param p3 a program to be executed in parallel
   * @param p4 a program to be executed in parallel
   * @param p5 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param executor the executor used to execute the programs in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <T3> the result type of {@code p3}
   * @param <T4> the result type of {@code p4}
   * @param <T5> the result type of {@code p5}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Program<S, E, T5> p5,
      Finisher6<T0, T1, T2, T3, T4, T5, R> finisher,
      Executor executor) {
    return zip(
        p0.fork(executor),
        p1.fork(executor),
        p2.fork(executor),
        p3.fork(executor),
        p4.fork(executor),
        p5.fork(executor),
        (f0, f1, f2, f3, f4, f5) -> Fiber.<S, E, R>joinAll(
            List.of(f0, f1, f2, f3, f4, f5),
            () -> Result.zip(f0.resultNow(), f1.resultNow(), f2.resultNow(), f3.resultNow(), f4.resultNow(), f5.resultNow(), finisher)))
      .flatMap(identity());
  }

  /**
   * Executes the given programs in parallel using the provided executor and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param p3 a program to be executed in parallel
   * @param p4 a program to be executed in parallel
   * @param p5 a program to be executed in parallel
   * @param p6 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param executor the executor used to execute the programs in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <T3> the result type of {@code p3}
   * @param <T4> the result type of {@code p4}
   * @param <T5> the result type of {@code p5}
   * @param <T6> the result type of {@code p6}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Program<S, E, T5> p5,
      Program<S, E, T6> p6,
      Finisher7<T0, T1, T2, T3, T4, T5, T6, R> finisher,
      Executor executor) {
    return zip(
        p0.fork(executor),
        p1.fork(executor),
        p2.fork(executor),
        p3.fork(executor),
        p4.fork(executor),
        p5.fork(executor),
        p6.fork(executor),
        (f0, f1, f2, f3, f4, f5, f6) -> Fiber.<S, E, R>joinAll(
            List.of(f0, f1, f2, f3, f4, f5, f6),
            () -> Result.zip(f0.resultNow(), f1.resultNow(), f2.resultNow(), f3.resultNow(), f4.resultNow(), f5.resultNow(), f6.resultNow(), finisher)))
      .flatMap(identity());
  }

  /**
   * Executes the given programs in parallel using the provided executor and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param p3 a program to be executed in parallel
   * @param p4 a program to be executed in parallel
   * @param p5 a program to be executed in parallel
   * @param p6 a program to be executed in parallel
   * @param p7 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param executor the executor used to execute the programs in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <T3> the result type of {@code p3}
   * @param <T4> the result type of {@code p4}
   * @param <T5> the result type of {@code p5}
   * @param <T6> the result type of {@code p6}
   * @param <T7> the result type of {@code p7}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Program<S, E, T5> p5,
      Program<S, E, T6> p6,
      Program<S, E, T7> p7,
      Finisher8<T0, T1, T2, T3, T4, T5, T6, T7, R> finisher,
      Executor executor) {
    return zip(
        p0.fork(executor),
        p1.fork(executor),
        p2.fork(executor),
        p3.fork(executor),
        p4.fork(executor),
        p5.fork(executor),
        p6.fork(executor),
        p7.fork(executor),
        (f0, f1, f2, f3, f4, f5, f6, f7) -> Fiber.<S, E, R>joinAll(
            List.of(f0, f1, f2, f3, f4, f5, f6, f7),
            () -> Result.zip(f0.resultNow(), f1.resultNow(), f2.resultNow(), f3.resultNow(), f4.resultNow(), f5.resultNow(), f6.resultNow(), f7.resultNow(), finisher)))
      .flatMap(identity());
  }

  /**
   * Executes the given programs in parallel using the provided executor and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param p3 a program to be executed in parallel
   * @param p4 a program to be executed in parallel
   * @param p5 a program to be executed in parallel
   * @param p6 a program to be executed in parallel
   * @param p7 a program to be executed in parallel
   * @param p8 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param executor the executor used to execute the programs in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <T3> the result type of {@code p3}
   * @param <T4> the result type of {@code p4}
   * @param <T5> the result type of {@code p5}
   * @param <T6> the result type of {@code p6}
   * @param <T7> the result type of {@code p7}
   * @param <T8> the result type of {@code p8}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, T8, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Program<S, E, T5> p5,
      Program<S, E, T6> p6,
      Program<S, E, T7> p7,
      Program<S, E, T8> p8,
      Finisher9<T0, T1, T2, T3, T4, T5, T6, T7, T8, R> finisher,
      Executor executor) {
    return zip(
        p0.fork(executor),
        p1.fork(executor),
        p2.fork(executor),
        p3.fork(executor),
        p4.fork(executor),
        p5.fork(executor),
        p6.fork(executor),
        p7.fork(executor),
        p8.fork(executor),
        (f0, f1, f2, f3, f4, f5, f6, f7, f8) -> Fiber.<S, E, R>joinAll(
            List.of(f0, f1, f2, f3, f4, f5, f6, f7, f8),
            () -> Result.zip(f0.resultNow(), f1.resultNow(), f2.resultNow(), f3.resultNow(), f4.resultNow(), f5.resultNow(), f6.resultNow(), f7.resultNow(), f8.resultNow(), finisher)))
      .flatMap(identity());
  }
  // END GENERATED parZip

  // BEGIN GENERATED parZip default executor (generate.py, do not edit)
  /**
   * Executes the given programs in parallel using virtual threads and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Finisher2<T0, T1, R> finisher) {
    return parZip(p0, p1, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Executes the given programs in parallel using virtual threads and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Finisher3<T0, T1, T2, R> finisher) {
    return parZip(p0, p1, p2, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Executes the given programs in parallel using virtual threads and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param p3 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <T3> the result type of {@code p3}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, T3, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Finisher4<T0, T1, T2, T3, R> finisher) {
    return parZip(p0, p1, p2, p3, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Executes the given programs in parallel using virtual threads and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param p3 a program to be executed in parallel
   * @param p4 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <T3> the result type of {@code p3}
   * @param <T4> the result type of {@code p4}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, T3, T4, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Finisher5<T0, T1, T2, T3, T4, R> finisher) {
    return parZip(p0, p1, p2, p3, p4, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Executes the given programs in parallel using virtual threads and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param p3 a program to be executed in parallel
   * @param p4 a program to be executed in parallel
   * @param p5 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <T3> the result type of {@code p3}
   * @param <T4> the result type of {@code p4}
   * @param <T5> the result type of {@code p5}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Program<S, E, T5> p5,
      Finisher6<T0, T1, T2, T3, T4, T5, R> finisher) {
    return parZip(p0, p1, p2, p3, p4, p5, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Executes the given programs in parallel using virtual threads and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param p3 a program to be executed in parallel
   * @param p4 a program to be executed in parallel
   * @param p5 a program to be executed in parallel
   * @param p6 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <T3> the result type of {@code p3}
   * @param <T4> the result type of {@code p4}
   * @param <T5> the result type of {@code p5}
   * @param <T6> the result type of {@code p6}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Program<S, E, T5> p5,
      Program<S, E, T6> p6,
      Finisher7<T0, T1, T2, T3, T4, T5, T6, R> finisher) {
    return parZip(p0, p1, p2, p3, p4, p5, p6, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Executes the given programs in parallel using virtual threads and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param p3 a program to be executed in parallel
   * @param p4 a program to be executed in parallel
   * @param p5 a program to be executed in parallel
   * @param p6 a program to be executed in parallel
   * @param p7 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <T3> the result type of {@code p3}
   * @param <T4> the result type of {@code p4}
   * @param <T5> the result type of {@code p5}
   * @param <T6> the result type of {@code p6}
   * @param <T7> the result type of {@code p7}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Program<S, E, T5> p5,
      Program<S, E, T6> p6,
      Program<S, E, T7> p7,
      Finisher8<T0, T1, T2, T3, T4, T5, T6, T7, R> finisher) {
    return parZip(p0, p1, p2, p3, p4, p5, p6, p7, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Executes the given programs in parallel using virtual threads and combines their results
   * using the finisher function.
   *
   * <p>
   * The execution is fail-fast: as soon as any program fails, the remaining programs are
   * cancelled and the resulting program fails with that error. If several programs fail, the
   * error returned is the first one to happen in time, not the first by position. Cancelled
   * programs stop at their next step and run their finalizers, and the resulting program
   * completes once they have stopped. Cancellation is cooperative, so code that is already
   * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
   *
   * @param p0 a program to be executed in parallel
   * @param p1 a program to be executed in parallel
   * @param p2 a program to be executed in parallel
   * @param p3 a program to be executed in parallel
   * @param p4 a program to be executed in parallel
   * @param p5 a program to be executed in parallel
   * @param p6 a program to be executed in parallel
   * @param p7 a program to be executed in parallel
   * @param p8 a program to be executed in parallel
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of {@code p1}
   * @param <T2> the result type of {@code p2}
   * @param <T3> the result type of {@code p3}
   * @param <T4> the result type of {@code p4}
   * @param <T5> the result type of {@code p5}
   * @param <T6> the result type of {@code p6}
   * @param <T7> the result type of {@code p7}
   * @param <T8> the result type of {@code p8}
   * @param <R> the type of the combined result
   * @return a new program representing the parallel computation
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, T8, R> Program<S, E, R> parZip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Program<S, E, T5> p5,
      Program<S, E, T6> p6,
      Program<S, E, T7> p7,
      Program<S, E, T8> p8,
      Finisher9<T0, T1, T2, T3, T4, T5, T6, T7, T8, R> finisher) {
    return parZip(p0, p1, p2, p3, p4, p5, p6, p7, p8, finisher, DEFAULT_EXECUTOR);
  }
  // END GENERATED parZip default executor

  // BEGIN GENERATED parZip resources (generate.py, do not edit)
  /**
   * Acquires the given resources in parallel using the provided executor and combines their values
   * using the finisher function.
   *
   * <p>
   * Each acquisition runs in its own program, and it waits for all of them, even if one fails: an
   * acquisition can't be cancelled, so whatever it acquires must be released. If all of them
   * succeed, they are released in reverse order, the last one first, like with
   * {@link Combine#zip(Resource, Resource, Finisher2)}. If any of them fails, the ones that succeeded
   * are released, with that failure as their {@link Outcome}, and then the failure goes on. If the
   * finisher throws an exception, all of them are released with it as their {@link Outcome}, the
   * last one first, and then the exception goes on.
   *
   * <p>
   * If several fail, an exception goes on rather than an error, because an error can't keep the
   * exception as suppressed and it would be lost: the first exception by position, with the other
   * exceptions added to it as suppressed. If none of them threw, the first error by position goes on.
   *
   * <p>
   * If the program that uses the resource is cancelled during the acquisition, it cancels all the
   * acquisitions, which stop only at the waits they wrap with their {@link Program.Poll}, and it
   * releases whatever they acquired.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param executor the executor used to acquire the resources in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Finisher2<T0, T1, R> finisher,
      Executor executor) {
    return Resource.eval(zip(
        r0.forkAcquisition(executor),
        r1.forkAcquisition(executor),
        (a0, a1) -> Resource.joinAll(
            List.of(a0, a1),
            () -> finisher.apply(a0.value(), a1.value()))))
      .flatMap(identity());
  }

  /**
   * Acquires the given resources in parallel using virtual threads and combines their values using
   * the finisher function, see {@link #parZip(Resource, Resource, Finisher2, Executor)}.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Finisher2<T0, T1, R> finisher) {
    return parZip(r0, r1, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Acquires the given resources in parallel using the provided executor and combines their values
   * using the finisher function.
   *
   * <p>
   * Each acquisition runs in its own program, and it waits for all of them, even if one fails: an
   * acquisition can't be cancelled, so whatever it acquires must be released. If all of them
   * succeed, they are released in reverse order, the last one first, like with
   * {@link Combine#zip(Resource, Resource, Finisher2)}. If any of them fails, the ones that succeeded
   * are released, with that failure as their {@link Outcome}, and then the failure goes on. If the
   * finisher throws an exception, all of them are released with it as their {@link Outcome}, the
   * last one first, and then the exception goes on.
   *
   * <p>
   * If several fail, an exception goes on rather than an error, because an error can't keep the
   * exception as suppressed and it would be lost: the first exception by position, with the other
   * exceptions added to it as suppressed. If none of them threw, the first error by position goes on.
   *
   * <p>
   * If the program that uses the resource is cancelled during the acquisition, it cancels all the
   * acquisitions, which stop only at the waits they wrap with their {@link Program.Poll}, and it
   * releases whatever they acquired.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param executor the executor used to acquire the resources in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Finisher3<T0, T1, T2, R> finisher,
      Executor executor) {
    return Resource.eval(zip(
        r0.forkAcquisition(executor),
        r1.forkAcquisition(executor),
        r2.forkAcquisition(executor),
        (a0, a1, a2) -> Resource.joinAll(
            List.of(a0, a1, a2),
            () -> finisher.apply(a0.value(), a1.value(), a2.value()))))
      .flatMap(identity());
  }

  /**
   * Acquires the given resources in parallel using virtual threads and combines their values using
   * the finisher function, see {@link #parZip(Resource, Resource, Resource, Finisher3, Executor)}.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Finisher3<T0, T1, T2, R> finisher) {
    return parZip(r0, r1, r2, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Acquires the given resources in parallel using the provided executor and combines their values
   * using the finisher function.
   *
   * <p>
   * Each acquisition runs in its own program, and it waits for all of them, even if one fails: an
   * acquisition can't be cancelled, so whatever it acquires must be released. If all of them
   * succeed, they are released in reverse order, the last one first, like with
   * {@link Combine#zip(Resource, Resource, Finisher2)}. If any of them fails, the ones that succeeded
   * are released, with that failure as their {@link Outcome}, and then the failure goes on. If the
   * finisher throws an exception, all of them are released with it as their {@link Outcome}, the
   * last one first, and then the exception goes on.
   *
   * <p>
   * If several fail, an exception goes on rather than an error, because an error can't keep the
   * exception as suppressed and it would be lost: the first exception by position, with the other
   * exceptions added to it as suppressed. If none of them threw, the first error by position goes on.
   *
   * <p>
   * If the program that uses the resource is cancelled during the acquisition, it cancels all the
   * acquisitions, which stop only at the waits they wrap with their {@link Program.Poll}, and it
   * releases whatever they acquired.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param r3 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param executor the executor used to acquire the resources in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <T3> the type of the value of {@code r3}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, T3, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Finisher4<T0, T1, T2, T3, R> finisher,
      Executor executor) {
    return Resource.eval(zip(
        r0.forkAcquisition(executor),
        r1.forkAcquisition(executor),
        r2.forkAcquisition(executor),
        r3.forkAcquisition(executor),
        (a0, a1, a2, a3) -> Resource.joinAll(
            List.of(a0, a1, a2, a3),
            () -> finisher.apply(a0.value(), a1.value(), a2.value(), a3.value()))))
      .flatMap(identity());
  }

  /**
   * Acquires the given resources in parallel using virtual threads and combines their values using
   * the finisher function, see {@link #parZip(Resource, Resource, Resource, Resource, Finisher4, Executor)}.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param r3 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <T3> the type of the value of {@code r3}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, T3, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Finisher4<T0, T1, T2, T3, R> finisher) {
    return parZip(r0, r1, r2, r3, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Acquires the given resources in parallel using the provided executor and combines their values
   * using the finisher function.
   *
   * <p>
   * Each acquisition runs in its own program, and it waits for all of them, even if one fails: an
   * acquisition can't be cancelled, so whatever it acquires must be released. If all of them
   * succeed, they are released in reverse order, the last one first, like with
   * {@link Combine#zip(Resource, Resource, Finisher2)}. If any of them fails, the ones that succeeded
   * are released, with that failure as their {@link Outcome}, and then the failure goes on. If the
   * finisher throws an exception, all of them are released with it as their {@link Outcome}, the
   * last one first, and then the exception goes on.
   *
   * <p>
   * If several fail, an exception goes on rather than an error, because an error can't keep the
   * exception as suppressed and it would be lost: the first exception by position, with the other
   * exceptions added to it as suppressed. If none of them threw, the first error by position goes on.
   *
   * <p>
   * If the program that uses the resource is cancelled during the acquisition, it cancels all the
   * acquisitions, which stop only at the waits they wrap with their {@link Program.Poll}, and it
   * releases whatever they acquired.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param r3 a resource to be acquired in parallel
   * @param r4 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param executor the executor used to acquire the resources in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <T3> the type of the value of {@code r3}
   * @param <T4> the type of the value of {@code r4}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, T3, T4, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Finisher5<T0, T1, T2, T3, T4, R> finisher,
      Executor executor) {
    return Resource.eval(zip(
        r0.forkAcquisition(executor),
        r1.forkAcquisition(executor),
        r2.forkAcquisition(executor),
        r3.forkAcquisition(executor),
        r4.forkAcquisition(executor),
        (a0, a1, a2, a3, a4) -> Resource.joinAll(
            List.of(a0, a1, a2, a3, a4),
            () -> finisher.apply(a0.value(), a1.value(), a2.value(), a3.value(), a4.value()))))
      .flatMap(identity());
  }

  /**
   * Acquires the given resources in parallel using virtual threads and combines their values using
   * the finisher function, see {@link #parZip(Resource, Resource, Resource, Resource, Resource, Finisher5, Executor)}.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param r3 a resource to be acquired in parallel
   * @param r4 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <T3> the type of the value of {@code r3}
   * @param <T4> the type of the value of {@code r4}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, T3, T4, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Finisher5<T0, T1, T2, T3, T4, R> finisher) {
    return parZip(r0, r1, r2, r3, r4, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Acquires the given resources in parallel using the provided executor and combines their values
   * using the finisher function.
   *
   * <p>
   * Each acquisition runs in its own program, and it waits for all of them, even if one fails: an
   * acquisition can't be cancelled, so whatever it acquires must be released. If all of them
   * succeed, they are released in reverse order, the last one first, like with
   * {@link Combine#zip(Resource, Resource, Finisher2)}. If any of them fails, the ones that succeeded
   * are released, with that failure as their {@link Outcome}, and then the failure goes on. If the
   * finisher throws an exception, all of them are released with it as their {@link Outcome}, the
   * last one first, and then the exception goes on.
   *
   * <p>
   * If several fail, an exception goes on rather than an error, because an error can't keep the
   * exception as suppressed and it would be lost: the first exception by position, with the other
   * exceptions added to it as suppressed. If none of them threw, the first error by position goes on.
   *
   * <p>
   * If the program that uses the resource is cancelled during the acquisition, it cancels all the
   * acquisitions, which stop only at the waits they wrap with their {@link Program.Poll}, and it
   * releases whatever they acquired.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param r3 a resource to be acquired in parallel
   * @param r4 a resource to be acquired in parallel
   * @param r5 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param executor the executor used to acquire the resources in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <T3> the type of the value of {@code r3}
   * @param <T4> the type of the value of {@code r4}
   * @param <T5> the type of the value of {@code r5}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Resource<S, E, T5> r5,
      Finisher6<T0, T1, T2, T3, T4, T5, R> finisher,
      Executor executor) {
    return Resource.eval(zip(
        r0.forkAcquisition(executor),
        r1.forkAcquisition(executor),
        r2.forkAcquisition(executor),
        r3.forkAcquisition(executor),
        r4.forkAcquisition(executor),
        r5.forkAcquisition(executor),
        (a0, a1, a2, a3, a4, a5) -> Resource.joinAll(
            List.of(a0, a1, a2, a3, a4, a5),
            () -> finisher.apply(a0.value(), a1.value(), a2.value(), a3.value(), a4.value(), a5.value()))))
      .flatMap(identity());
  }

  /**
   * Acquires the given resources in parallel using virtual threads and combines their values using
   * the finisher function, see {@link #parZip(Resource, Resource, Resource, Resource, Resource, Resource, Finisher6, Executor)}.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param r3 a resource to be acquired in parallel
   * @param r4 a resource to be acquired in parallel
   * @param r5 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <T3> the type of the value of {@code r3}
   * @param <T4> the type of the value of {@code r4}
   * @param <T5> the type of the value of {@code r5}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Resource<S, E, T5> r5,
      Finisher6<T0, T1, T2, T3, T4, T5, R> finisher) {
    return parZip(r0, r1, r2, r3, r4, r5, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Acquires the given resources in parallel using the provided executor and combines their values
   * using the finisher function.
   *
   * <p>
   * Each acquisition runs in its own program, and it waits for all of them, even if one fails: an
   * acquisition can't be cancelled, so whatever it acquires must be released. If all of them
   * succeed, they are released in reverse order, the last one first, like with
   * {@link Combine#zip(Resource, Resource, Finisher2)}. If any of them fails, the ones that succeeded
   * are released, with that failure as their {@link Outcome}, and then the failure goes on. If the
   * finisher throws an exception, all of them are released with it as their {@link Outcome}, the
   * last one first, and then the exception goes on.
   *
   * <p>
   * If several fail, an exception goes on rather than an error, because an error can't keep the
   * exception as suppressed and it would be lost: the first exception by position, with the other
   * exceptions added to it as suppressed. If none of them threw, the first error by position goes on.
   *
   * <p>
   * If the program that uses the resource is cancelled during the acquisition, it cancels all the
   * acquisitions, which stop only at the waits they wrap with their {@link Program.Poll}, and it
   * releases whatever they acquired.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param r3 a resource to be acquired in parallel
   * @param r4 a resource to be acquired in parallel
   * @param r5 a resource to be acquired in parallel
   * @param r6 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param executor the executor used to acquire the resources in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <T3> the type of the value of {@code r3}
   * @param <T4> the type of the value of {@code r4}
   * @param <T5> the type of the value of {@code r5}
   * @param <T6> the type of the value of {@code r6}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Resource<S, E, T5> r5,
      Resource<S, E, T6> r6,
      Finisher7<T0, T1, T2, T3, T4, T5, T6, R> finisher,
      Executor executor) {
    return Resource.eval(zip(
        r0.forkAcquisition(executor),
        r1.forkAcquisition(executor),
        r2.forkAcquisition(executor),
        r3.forkAcquisition(executor),
        r4.forkAcquisition(executor),
        r5.forkAcquisition(executor),
        r6.forkAcquisition(executor),
        (a0, a1, a2, a3, a4, a5, a6) -> Resource.joinAll(
            List.of(a0, a1, a2, a3, a4, a5, a6),
            () -> finisher.apply(a0.value(), a1.value(), a2.value(), a3.value(), a4.value(), a5.value(), a6.value()))))
      .flatMap(identity());
  }

  /**
   * Acquires the given resources in parallel using virtual threads and combines their values using
   * the finisher function, see {@link #parZip(Resource, Resource, Resource, Resource, Resource, Resource, Resource, Finisher7, Executor)}.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param r3 a resource to be acquired in parallel
   * @param r4 a resource to be acquired in parallel
   * @param r5 a resource to be acquired in parallel
   * @param r6 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <T3> the type of the value of {@code r3}
   * @param <T4> the type of the value of {@code r4}
   * @param <T5> the type of the value of {@code r5}
   * @param <T6> the type of the value of {@code r6}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Resource<S, E, T5> r5,
      Resource<S, E, T6> r6,
      Finisher7<T0, T1, T2, T3, T4, T5, T6, R> finisher) {
    return parZip(r0, r1, r2, r3, r4, r5, r6, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Acquires the given resources in parallel using the provided executor and combines their values
   * using the finisher function.
   *
   * <p>
   * Each acquisition runs in its own program, and it waits for all of them, even if one fails: an
   * acquisition can't be cancelled, so whatever it acquires must be released. If all of them
   * succeed, they are released in reverse order, the last one first, like with
   * {@link Combine#zip(Resource, Resource, Finisher2)}. If any of them fails, the ones that succeeded
   * are released, with that failure as their {@link Outcome}, and then the failure goes on. If the
   * finisher throws an exception, all of them are released with it as their {@link Outcome}, the
   * last one first, and then the exception goes on.
   *
   * <p>
   * If several fail, an exception goes on rather than an error, because an error can't keep the
   * exception as suppressed and it would be lost: the first exception by position, with the other
   * exceptions added to it as suppressed. If none of them threw, the first error by position goes on.
   *
   * <p>
   * If the program that uses the resource is cancelled during the acquisition, it cancels all the
   * acquisitions, which stop only at the waits they wrap with their {@link Program.Poll}, and it
   * releases whatever they acquired.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param r3 a resource to be acquired in parallel
   * @param r4 a resource to be acquired in parallel
   * @param r5 a resource to be acquired in parallel
   * @param r6 a resource to be acquired in parallel
   * @param r7 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param executor the executor used to acquire the resources in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <T3> the type of the value of {@code r3}
   * @param <T4> the type of the value of {@code r4}
   * @param <T5> the type of the value of {@code r5}
   * @param <T6> the type of the value of {@code r6}
   * @param <T7> the type of the value of {@code r7}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Resource<S, E, T5> r5,
      Resource<S, E, T6> r6,
      Resource<S, E, T7> r7,
      Finisher8<T0, T1, T2, T3, T4, T5, T6, T7, R> finisher,
      Executor executor) {
    return Resource.eval(zip(
        r0.forkAcquisition(executor),
        r1.forkAcquisition(executor),
        r2.forkAcquisition(executor),
        r3.forkAcquisition(executor),
        r4.forkAcquisition(executor),
        r5.forkAcquisition(executor),
        r6.forkAcquisition(executor),
        r7.forkAcquisition(executor),
        (a0, a1, a2, a3, a4, a5, a6, a7) -> Resource.joinAll(
            List.of(a0, a1, a2, a3, a4, a5, a6, a7),
            () -> finisher.apply(a0.value(), a1.value(), a2.value(), a3.value(), a4.value(), a5.value(), a6.value(), a7.value()))))
      .flatMap(identity());
  }

  /**
   * Acquires the given resources in parallel using virtual threads and combines their values using
   * the finisher function, see {@link #parZip(Resource, Resource, Resource, Resource, Resource, Resource, Resource, Resource, Finisher8, Executor)}.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param r3 a resource to be acquired in parallel
   * @param r4 a resource to be acquired in parallel
   * @param r5 a resource to be acquired in parallel
   * @param r6 a resource to be acquired in parallel
   * @param r7 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <T3> the type of the value of {@code r3}
   * @param <T4> the type of the value of {@code r4}
   * @param <T5> the type of the value of {@code r5}
   * @param <T6> the type of the value of {@code r6}
   * @param <T7> the type of the value of {@code r7}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Resource<S, E, T5> r5,
      Resource<S, E, T6> r6,
      Resource<S, E, T7> r7,
      Finisher8<T0, T1, T2, T3, T4, T5, T6, T7, R> finisher) {
    return parZip(r0, r1, r2, r3, r4, r5, r6, r7, finisher, DEFAULT_EXECUTOR);
  }

  /**
   * Acquires the given resources in parallel using the provided executor and combines their values
   * using the finisher function.
   *
   * <p>
   * Each acquisition runs in its own program, and it waits for all of them, even if one fails: an
   * acquisition can't be cancelled, so whatever it acquires must be released. If all of them
   * succeed, they are released in reverse order, the last one first, like with
   * {@link Combine#zip(Resource, Resource, Finisher2)}. If any of them fails, the ones that succeeded
   * are released, with that failure as their {@link Outcome}, and then the failure goes on. If the
   * finisher throws an exception, all of them are released with it as their {@link Outcome}, the
   * last one first, and then the exception goes on.
   *
   * <p>
   * If several fail, an exception goes on rather than an error, because an error can't keep the
   * exception as suppressed and it would be lost: the first exception by position, with the other
   * exceptions added to it as suppressed. If none of them threw, the first error by position goes on.
   *
   * <p>
   * If the program that uses the resource is cancelled during the acquisition, it cancels all the
   * acquisitions, which stop only at the waits they wrap with their {@link Program.Poll}, and it
   * releases whatever they acquired.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param r3 a resource to be acquired in parallel
   * @param r4 a resource to be acquired in parallel
   * @param r5 a resource to be acquired in parallel
   * @param r6 a resource to be acquired in parallel
   * @param r7 a resource to be acquired in parallel
   * @param r8 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param executor the executor used to acquire the resources in parallel
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <T3> the type of the value of {@code r3}
   * @param <T4> the type of the value of {@code r4}
   * @param <T5> the type of the value of {@code r5}
   * @param <T6> the type of the value of {@code r6}
   * @param <T7> the type of the value of {@code r7}
   * @param <T8> the type of the value of {@code r8}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, T8, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Resource<S, E, T5> r5,
      Resource<S, E, T6> r6,
      Resource<S, E, T7> r7,
      Resource<S, E, T8> r8,
      Finisher9<T0, T1, T2, T3, T4, T5, T6, T7, T8, R> finisher,
      Executor executor) {
    return Resource.eval(zip(
        r0.forkAcquisition(executor),
        r1.forkAcquisition(executor),
        r2.forkAcquisition(executor),
        r3.forkAcquisition(executor),
        r4.forkAcquisition(executor),
        r5.forkAcquisition(executor),
        r6.forkAcquisition(executor),
        r7.forkAcquisition(executor),
        r8.forkAcquisition(executor),
        (a0, a1, a2, a3, a4, a5, a6, a7, a8) -> Resource.joinAll(
            List.of(a0, a1, a2, a3, a4, a5, a6, a7, a8),
            () -> finisher.apply(a0.value(), a1.value(), a2.value(), a3.value(), a4.value(), a5.value(), a6.value(), a7.value(), a8.value()))))
      .flatMap(identity());
  }

  /**
   * Acquires the given resources in parallel using virtual threads and combines their values using
   * the finisher function, see {@link #parZip(Resource, Resource, Resource, Resource, Resource, Resource, Resource, Resource, Resource, Finisher9, Executor)}.
   *
   * @param r0 a resource to be acquired in parallel
   * @param r1 a resource to be acquired in parallel
   * @param r2 a resource to be acquired in parallel
   * @param r3 a resource to be acquired in parallel
   * @param r4 a resource to be acquired in parallel
   * @param r5 a resource to be acquired in parallel
   * @param r6 a resource to be acquired in parallel
   * @param r7 a resource to be acquired in parallel
   * @param r8 a resource to be acquired in parallel
   * @param finisher the function used to combine the values
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <T3> the type of the value of {@code r3}
   * @param <T4> the type of the value of {@code r4}
   * @param <T5> the type of the value of {@code r5}
   * @param <T6> the type of the value of {@code r6}
   * @param <T7> the type of the value of {@code r7}
   * @param <T8> the type of the value of {@code r8}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, T8, R> Resource<S, E, R> parZip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Resource<S, E, T5> r5,
      Resource<S, E, T6> r6,
      Resource<S, E, T7> r7,
      Resource<S, E, T8> r8,
      Finisher9<T0, T1, T2, T3, T4, T5, T6, T7, T8, R> finisher) {
    return parZip(r0, r1, r2, r3, r4, r5, r6, r7, r8, finisher, DEFAULT_EXECUTOR);
  }
  // END GENERATED parZip resources

  static <S, E, T> Program<S, E, T> timeout(
      Program<S, E, T> program, Delay delay, Program<S, E, T> onTimeout, Executor executor) {
    if (delay.isZero()) {
      return onTimeout;
    }
    if (delay.isMax()) {
      return program;
    }

    return pipe(
        fork(program, executor),
        work -> Fiber.timeout(work, delay, onTimeout));
  }

  /**
   * Forks all the programs, and then waits for them with the given combinator.
   *
   * <p>The forks are evaluated inside the async callback, so the combinator gets the fibers as
   * soon as they are all started.
   */
  private static <S, E, T, R> Program<S, E, R> forkAllAndThen(
      Executor executor,
      Collection<? extends Program<S, E, ? extends T>> programs,
      Function<Collection<Fiber<E, T>>, Program<S, E, R>> combinator) {
    var forked = forkAll(executor, programs);

    return Program.<S, E, Program<S, E, R>>async(
        (state, future) -> {
          try {
            future.complete(evalAll(state, forked).map(combinator));
          } catch (Throwable e) {
            Fatal.rethrowIfFatal(e);
            future.completeExceptionally(e);
          }
        })
        .flatMap(identity());
  }

  private static <S, E, T> Collection<Program<S, E, Fiber<E, T>>> forkAll(
      Executor executor, Collection<? extends Program<S, E, ? extends T>> programs) {
    return programs.stream()
        .map(Concurrent::<S, E, T>narrow)
        .map(p -> p.fork(executor))
        .toList();
  }

  @SuppressWarnings("unchecked")
  private static <S, E, T> Program<S, E, T> narrow(Program<S, E, ? extends T> program) {
    return (Program<S, E, T>) program;
  }

}
