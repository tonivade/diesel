/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Fatal.rethrowIfFatal;
import static com.github.tonivade.diesel.Fatal.sneakyThrow;

import com.github.tonivade.diesel.internal.Scheduler;

import com.github.tonivade.diesel.AST.Access;
import com.github.tonivade.diesel.AST.Async;
import com.github.tonivade.diesel.AST.Catch;
import com.github.tonivade.diesel.AST.Finalize;
import com.github.tonivade.diesel.AST.FlatMap;
import com.github.tonivade.diesel.AST.FlatMapError;
import com.github.tonivade.diesel.AST.FoldMap;
import com.github.tonivade.diesel.AST.Local;
import com.github.tonivade.diesel.AST.Forked;
import com.github.tonivade.diesel.AST.Memoized;
import com.github.tonivade.diesel.AST.Polled;
import com.github.tonivade.diesel.AST.Pure;
import com.github.tonivade.diesel.AST.Raise;
import com.github.tonivade.diesel.AST.Suspend;
import com.github.tonivade.diesel.AST.Transformed;
import com.github.tonivade.diesel.AST.Uncancelable;
import com.github.tonivade.diesel.AST.UncancelableWith;
import com.github.tonivade.diesel.Frame.CatchFrame;
import com.github.tonivade.diesel.Frame.FinalizerFrame;
import com.github.tonivade.diesel.Frame.FoldFrame;
import com.github.tonivade.diesel.Frame.LeaderFrame;
import com.github.tonivade.diesel.Frame.LocalFrame;
import com.github.tonivade.diesel.Frame.Region;
import com.github.tonivade.diesel.Frame.RemaskFrame;
import com.github.tonivade.diesel.Frame.TransformFrame;
import com.github.tonivade.diesel.Frame.UnmaskFrame;
import com.github.tonivade.diesel.Program.Poll;
import com.github.tonivade.diesel.Result.Failure;
import com.github.tonivade.diesel.Result.Success;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

final class Interpreter {

  /**
   * Starts a program on the executor and returns the future of its result, see {@link #runForked}.
   *
   * <p>The program gets a root token, not tracked by any parent: it isn't linked to the caller, so
   * cancelling the program that calls it, if any, doesn't cancel it. Only its future does.
   */
  static <S, E, T> CancelableFuture<Result<E, T>> runAsync(
      Program<S, E, T> program, @Nullable S state, Executor executor) {
    return runAsync(program, state, executor, _ -> {});
  }

  /**
   * Like {@link #runAsync(Program, Object, Executor)}, but calls {@code beforeStart} with the
   * future before the program is started, when it can't have completed yet, so a callback
   * registered there always runs where the program ends, and is called even if the program throws
   * a fatal error in the calling thread, like with an executor that runs it right away.
   */
  static <S, E, T> CancelableFuture<Result<E, T>> runAsync(
      Program<S, E, T> program, @Nullable S state, Executor executor,
      Consumer<? super CancelableFuture<Result<E, T>>> beforeStart) {
    var token = CancelToken.newRoot();
    var future = new CancelableFuture<Result<E, T>>(token);
    beforeStart.accept(future);
    return start(state, program, executor, token, future);
  }

  @SuppressWarnings({ "unchecked", "rawtypes" })
  static <S, E, T> Result<E, T> run(Program<S, E, T> program, @Nullable S initialState, CancelToken token) {
    Program<?, ?, ?> current = program;
    Deque<Frame> stack = new ArrayDeque<>();
    Deque<Region> regions = new ArrayDeque<>();
    @Nullable Object state = initialState;

    while (true) {
      try {
        // a cancelled program stops at the start of its next step, unwinding the stack like an
        // exception so the finalizers run
        if (shouldStop(token, regions, current)) {
          throw cancellation(token, current);
        }
        // the order of the cases matters: the switch is compiled as a chain of type checks in this
        // order, so the most frequent steps go first and the rare ones at the end
        switch (current) {
          case null -> {
            return sneakyThrow(new NullPointerException("program cannot be null"));
          }
          case Pure(var result) -> {
            var currentResult = result;
            var resumed = false;
            var checkCancellation = false;

            while (!resumed) {
              if (checkCancellation) {
                if (shouldStop(token, regions, current)) {
                  throw cancellation(token, current);
                }
                checkCancellation = false;
              }
              switch (stack.poll()) {
                case null -> {
                  return (Result<E, T>) currentResult;
                }
                case TransformFrame(var transform) -> {
                  currentResult = transform.apply(currentResult);
                  checkCancellation = true;
                }
                case FoldFrame(var onFailure, var onSuccess) -> {
                  var next = currentResult instanceof Success ? onSuccess : onFailure;
                  if (next == null) {
                    // nobody handles this side: the result goes on as it is, and like any other
                    // step, it's a point where a cancellation can stop the program
                    checkCancellation = true;
                  } else {
                    current = next.apply(switch (currentResult) {
                      case Success<?, ?>(var value) -> value;
                      case Failure<?, ?>(var error) -> error;
                    });
                    resumed = true;
                  }
                }
                case FinalizerFrame(var finalizer) -> {
                  var finalResult = currentResult;
                  // run the finalizer and then continue with the result, unless the finalizer throws
                  stack.push(Frame.fold(Program::failure, _ -> Program.from(finalResult)));
                  enterUncancelable(stack, regions);
                  current = Program.suspend(() -> finalizer.apply(Outcome.from(finalResult)));
                  resumed = true;
                }
                case UnmaskFrame(var region) -> regions.remove(region);
                case RemaskFrame(var region) -> regions.push(region);
                case LocalFrame(var previous) -> {
                  state = previous;
                }
                case CatchFrame _ -> {
                  // leaving a catchAll scope normally, its handler no longer applies
                }
                case LeaderFrame _ -> {
                  // the memoized program has published its result
                }
              }
            }
          }
          case FlatMap(var source, var next) -> {
            stack.push(Frame.fold(null, (Function<Object, Program<?, ?, ?>>) next));
            current = source;
          }
          case Transformed(var source, var transform) -> {
            stack.push(Frame.transform((Function<Result<?, ?>, Result<?, ?>>) transform));
            current = source;
          }
          case FoldMap(var source, var onFailure, var onSuccess) -> {
            stack.push(Frame.fold(
                (Function<Object, Program<?, ?, ?>>) onFailure,
                (Function<Object, Program<?, ?, ?>>) onSuccess));
            current = source;
          }
          case FlatMapError(var source, var next) -> {
            stack.push(Frame.fold((Function<Object, Program<?, ?, ?>>) next, null));
            current = source;
          }
          case Suspend(var supplier) -> {
            current = supplier.get();
          }
          case Catch(var source, var recover) -> {
            stack.push(Frame.catch_((Function<Throwable, Program<?, ?, ?>>) recover));
            current = source;
          }
          case Raise(var throwable) -> {
            return sneakyThrow(throwable.get());
          }
          case Finalize(var source, var finalizer) -> {
            stack.push(Frame.finalizer((Function<Outcome<?, ?>, Program<?, Void, ?>>) finalizer));
            current = source;
          }
          case Access(var mapper) -> {
            var f = (Function<Object, Program<?, ?, ?>>) mapper;
            current = f.apply(state);
          }
          case Local(var source, var mapper) -> {
            var f = (Function<Object, Object>) mapper;
            // a LocalFrame on top already restores the environment from before it, and nothing runs
            // between the two when they are popped, so a recursion through local doesn't grow the
            // stack
            if (!(stack.peek() instanceof LocalFrame)) {
              stack.push(Frame.local(state));
            }
            state = f.apply(state);
            current = source;
          }
          case Async(var callback) -> {
            var async = (BiConsumer<Object, CompletableFuture<?>>) callback;
            var result = regions.isEmpty() ?
                awaitCancelable(state, async, token) : awaitUncancelable(state, async);
            current = Program.from(result);
          }
          case Uncancelable(var source) -> {
            enterUncancelable(stack, regions);
            current = source;
          }
          case UncancelableWith(var body) -> {
            var region = enterUncancelable(stack, regions);
            current = body.apply(createPoll(region));
          }
          case Polled(var source, var region) -> {
            if (regions.peek() == region) {
              regions.pop();
              stack.push(Frame.remask(region));
            }
            current = source;
          }
          case Forked forked -> {
            // a fork started in an uncancelable region, like a finalizer, can't be cancelled either.
            // It isn't tracked by the parent either, so the parent doesn't wait for it: the
            // programs that wait for their forks, like timeout or par*, are not affected. A daemon
            // fork has no parent either, by definition
            var parent = forked.daemon() || !regions.isEmpty() ? CancelToken.NONE : token;
            current = Program.success(new Fiber<>(startFork(state, parent, forked.current(), forked.executor())));
          }
          case Memoized<?, ?, ?> memoized -> {
            current = memoized.run(leader -> stack.push(Frame.leader(leader)));
          }
        }
      } catch (Throwable e) {
        // a fatal error leaves right away: no catchAll and no finalizers, see Fatal. The memoized
        // programs this evaluation runs for others are told first, so they don't wait forever
        if (Fatal.isFatal(e)) {
          abandonLeaders(stack, e);
          throw (VirtualMachineError) e;
        }
        // unwind to the nearest catchAll, discarding the continuations inside its scope and
        // running the finalizers found on the way
        var resumed = false;
        while (!resumed) {
          switch (stack.poll()) {
            case null -> {
              return sneakyThrow(e);
            }
            case CatchFrame(var recover) -> {
              // run the handler inside the loop so an exception it throws reaches an outer catchAll.
              // A cancelled program never runs it: shouldStop stops it before the next step, and the
              // unwinding goes on, so a cancellation can't be caught. The step is marked, so that
              // cancellation keeps the exception as suppressed
              current = new Suspend(new Recover(recover, e));
              resumed = true;
            }
            case FinalizerFrame(var finalizer) -> {
              // cancelled if this program's own cancellation is what is unwinding, also when the
              // finalizer was installed inside an uncancelable region around a polled program,
              // like the release of bracketCase. The cancellation of a joined fiber is recorded
              // with the token of that fiber, so it's Errored even if this program is cancelled
              // while it unwinds
              var outcome = e instanceof CancelToken.CancelledException cancelled && cancelled.isFrom(token)
                  ? Outcome.canceled()
                  : Outcome.errored(e);
              // run the finalizer, then keep unwinding with the same exception
              runFinalizer(stack, regions, e);
              current = Program.suspend(() -> finalizer.apply(outcome));
              resumed = true;
            }
            case UnmaskFrame(var region) -> regions.remove(region);
            case RemaskFrame(var region) -> regions.push(region);
            case LocalFrame(var previous) -> {
              state = previous;
            }
            case FoldFrame _ -> {
              // a continuation inside the catchAll scope, discarded
            }
            case TransformFrame _ -> {
              // a continuation inside the catchAll scope, discarded
            }
            case LeaderFrame _ -> {
              // the finalizer of the memoized program, already run, has let the others try again
            }
          }
        }
      }
    }
  }

  // the stack is discarded anyway: the fatal error leaves the interpreter
  private static void abandonLeaders(Deque<Frame> stack, Throwable fatal) {
    for (var frame : stack) {
      if (frame instanceof LeaderFrame(var onFatal)) {
        onFatal.accept(fatal);
      }
    }
  }

  /**
   * Whether a cancelled program has to stop before running the current step.
   *
   * <p>A cancelled program stops at its next step, except in two cases:
   * <ul>
   *   <li>Inside an uncancelable region ({@code masked > 0}), like a finalizer: the cleanup has to
   *   run to completion.</li>
   *   <li>When the step installs a finalizer ({@link Finalize}). {@code bracket} acquires the resource
   *   in an uncancelable region, and the step right after it installs the release. Stopping there
   *   would leave the resource acquired with no release to run, so a finalizer is always installed
   *   and the program stops at the step after it, running the finalizer while it unwinds.</li>
   * </ul>
   */
  private static boolean shouldStop(CancelToken token, Deque<Region> regions, Program<?, ?, ?> current) {
    if (!regions.isEmpty() || current instanceof Finalize) {
      return false;
    }
    return token.isCancelled();
  }

  /**
   * Waits for an async computation, like a sleep or a future, that can be cancelled.
   *
   * <p>A waiting program doesn't reach the cancellation check of the next step, so the wait has to
   * be woken up: until the wait is over, a cancellation of the program fails the future it is
   * waiting on, and {@code join()} throws right away.
   */
  private static Result<?, ?> awaitCancelable(
      @Nullable Object state, BiConsumer<Object, CompletableFuture<?>> async, CancelToken token) {
    var future = new CompletableFuture<Result<?, ?>>();
    var wakeUpOnCancel = token.onCancel(() -> future.completeExceptionally(new CancelToken.CancelledException(token)));
    try {
      async.accept(state, future);
      return joinOrThrows(future);
    } finally {
      // the wait is over, so stop listening, otherwise the token keeps a callback for each wait
      wakeUpOnCancel.remove();
    }
  }

  /**
   * Waits for an async computation in an uncancelable region, like a finalizer: the wait isn't
   * woken up by a cancellation, and the programs the computation evaluates, like the forks of
   * {@code par*}, can't be cancelled either.
   */
  private static <S> Result<?, ?> awaitUncancelable(
      @Nullable S state, BiConsumer<S, CompletableFuture<?>> async) {
    var future = new CompletableFuture<Result<?, ?>>();
    ScopedValue.where(CancelToken.CURRENT, CancelToken.NONE).run(() -> async.accept(state, future));
    return joinOrThrows(future);
  }

  /**
   * Waits for the future and throws the original exception if it fails.
   *
   * <p>The futures of the forked programs are combined with methods like {@code thenApply}, which
   * wrap the exception of a failed future in a {@link CompletionException}. Without unwrapping it,
   * a {@code catchAll} would receive the wrapper instead of the exception the program raised.
   */
  private static Result<?, ?> joinOrThrows(CompletableFuture<Result<?, ?>> future) {
    try {
      return Scheduler.current().join(future);
    } catch (CompletionException e) {
      return sneakyThrow(e.getCause() != null ? e.getCause() : e);
    } catch (CancellationException e) {
      // join wraps a cancellation in a new CancellationException: unwrap the one of the interpreter,
      // which records whose cancellation it is
      return sneakyThrow(e.getCause() instanceof CancelToken.CancelledException cancelled ? cancelled : e);
    }
  }

  /**
   * Prepares the stack to run a finalizer while unwinding an exception: the finalizer can't be
   * cancelled, and once it's done the same exception goes on. If the finalizer throws too, its
   * exception is added as suppressed to the one being unwound, like try-with-resources does, so
   * neither is lost. It compares the instances because an exception can't suppress itself.
   */
  @SuppressWarnings("ReferenceEquality")
  private static void runFinalizer(Deque<Frame> stack, Deque<Region> regions, Throwable e) {
    // resumes the unwinding once the finalizer is done, marked so the cancellation keeps it
    stack.push(Frame.fold(
        _ -> Program.raise(new Resume(e)),
        _ -> Program.raise(new Resume(e))));
    enterUncancelable(stack, regions);
    // inside the region, so the handler runs even if the program is being cancelled
    stack.push(Frame.catch_(error -> {
      if (error != e) {
        e.addSuppressed(error);
      }
      // finishes normally, so the fold below raises e again outside the region, like when the
      // finalizer succeeds: if the program is being cancelled, the cancellation takes over there
      // and keeps e as suppressed
      return Program.unit();
    }));
  }

  /**
   * The exception that stops a cancelled program at its next step.
   *
   * <p>If that step resumes the unwinding of an exception after a finalizer, or runs the handler
   * of a {@code catchAll} for it, the program was cancelled while that exception was going on. The
   * program ends cancelled, but the exception isn't lost: it's added as suppressed, like
   * try-with-resources does. If it was already the cancellation of this program, it goes on as it
   * is, with the exceptions it already carries.
   *
   * <p>Only an exception that nobody has handled yet is kept. Once the handler of a
   * {@code catchAll} has received it, it's handled, like in the body of a {@code catch}: a
   * cancellation that arrives while the handler runs stops the program it returns, and doesn't
   * keep the exception.
   */
  private static Throwable cancellation(CancelToken token, Program<?, ?, ?> current) {
    var pending = switch (current) {
      case Raise<?, ?, ?>(Resume(var error)) -> error;
      case Suspend<?, ?, ?>(Recover(_, var error)) -> error;
      default -> null;
    };
    if (pending instanceof CancelToken.CancelledException cancelled && cancelled.isFrom(token)) {
      return cancelled;
    }
    var cancelled = new CancelToken.CancelledException(token);
    if (pending != null) {
      cancelled.addSuppressed(pending);
    }
    return cancelled;
  }

  // the handler of a catchAll for an exception that is being unwound. It only marks the step before
  // the handler runs: once the handler has received the exception, it's handled
  private record Recover(Function<Throwable, Program<?, ?, ?>> recover, Throwable error)
      implements Supplier<Program<?, ?, ?>> {
    @Override
    public Program<?, ?, ?> get() {
      return recover.apply(error);
    }
  }

  // the exception being unwound when a finalizer ran, raised again once the finalizer is done
  private record Resume(Throwable error) implements Supplier<Throwable> {
    @Override
    public Throwable get() {
      return error;
    }
  }

  // the region ends when the UnmaskFrame is popped
  private static Region enterUncancelable(Deque<Frame> stack, Deque<Region> regions) {
    var region = new Region();
    regions.push(region);
    stack.push(Frame.unmask(region));
    return region;
  }

  /**
   * Starts a forked program on the executor and returns the future of its result.
   *
   * <p>The forked program gets its own token, a child of {@code parent}: cancelling the parent
   * cancels it, but cancelling it doesn't affect the parent. The returned future cancels that token
   * when it is cancelled, and it only completes once the program has stopped, see
   * {@link #runForked}.
   *
   * <p>The future is tracked by the parent from the start, so the parent can wait for it to stop
   * when it ends. If the executor refuses to run the program, the future fails with that error,
   * otherwise the parent would wait for it forever. The error is not thrown, so the combinators,
   * like {@code parZip}, see a failed program and cancel the ones they already started. A fatal
   * error is thrown too, see {@link Fatal}.
   */
  static <S, E, T> CancelableFuture<Result<E, T>> startFork(
      @Nullable S state, CancelToken parent, Program<S, E, T> program, Executor executor) {
    var token = parent.newChild();
    var future = new CancelableFuture<Result<E, T>>(token);
    parent.trackFork(future);
    return start(state, program, executor, token, future);
  }

  private static <S, E, T> CancelableFuture<Result<E, T>> start(
      @Nullable S state, Program<S, E, T> program, Executor executor,
      CancelToken token, CancelableFuture<Result<E, T>> future) {
    // read here: the executor can run the program in a thread that doesn't inherit it
    var scheduler = Scheduler.current();
    try {
      scheduler.execute(executor, () -> runForked(state, token, scheduler, program, future));
    } catch (Throwable e) {
      // claimed like runForked does: if a cancellation claimed it first, the future is already
      // completed as cancelled, and failing it again would overwrite how it ended
      if (future.start()) {
        token.detachFromParent();
        future.fail(e, false);
      }
      rethrowIfFatal(e);
    }
    return future;
  }

  /**
   * Runs a forked program and completes its future.
   *
   * <p>The token is bound to {@link CancelToken#CURRENT} while the program runs, so the programs
   * evaluated in a nested {@code eval}, like the forks of {@code par*}, are its children too. The
   * {@link Scheduler} of the program that forks it is bound the same way.
   *
   * <p>The future is completed last, so whoever waits for it continues only when everything
   * related to the program is done: the forks it started and left running, cancelled through the
   * token, have stopped too; and its token doesn't listen to the parent anymore.
   */
  private static <S, E, T> void runForked(
      @Nullable S state, CancelToken token, Scheduler scheduler, Program<S, E, T> program,
      CancelableFuture<Result<E, T>> future) {
    if (!future.start()) {
      // cancelled before it started: its future is already completed
      return;
    }
    Result<E, T> result = null;
    Throwable error = null;
    try {
      result = ScopedValue.where(CancelToken.CURRENT, token)
          .where(Scheduler.CURRENT, scheduler)
          .call(() -> run(program, state, token));
    } catch (Throwable e) {
      error = e;
    }
    // read when the program stops: a cancellation that arrives later doesn't change how it ended
    var cancelled = token.isCancelled();
    // however it ended, the forks still running are cancelled and awaited, so they don't outlive
    // it. A fork that hasn't started yet completes as soon as it's cancelled, so a parent never
    // waits for a child queued behind it, like on a single thread executor
    token.cancel();
    token.awaitForks(scheduler);
    // otherwise the parent keeps a callback for each program it has ever forked
    token.detachFromParent();
    if (error != null) {
      future.fail(error, cancelled);
      // after completing the future, so the parent fails instead of waiting forever
      rethrowIfFatal(error);
    } else {
      future.complete(result);
    }
  }

  private static Poll createPoll(Region region) {
    return new Poll() {
      @Override
      public <S1, E1, T1> Program<S1, E1, T1> apply(Program<S1, E1, T1> program) {
        return new Polled<>(program, region);
      }
    };
  }
}
