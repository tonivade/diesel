/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.branch;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Program.raise;
import static com.github.tonivade.diesel.Program.supply;
import static com.github.tonivade.diesel.Program.uncancelable;
import static com.github.tonivade.diesel.Program.unit;
import static com.github.tonivade.diesel.Tuple2.tuple;

import java.io.Serial;

/**
 * A synchronization aid that allows a set of programs to wait for each other
 * until all of them reach a common barrier point.
 *
 * <p>The barrier is cyclic: after all participants arrive, they are released
 * and a new generation starts automatically.
 *
 * <p>If a participant is cancelled while waiting, like when its {@code timeout} expires, the
 * barrier is broken: the other participants waiting fail with {@link BrokenBarrierException}, and
 * so does every participant that arrives later, until the barrier is {@linkplain #reset() reset}.
 *
 * <p>The types of the state and the error aren't parameters of the class but of each operation,
 * so the same barrier can be used in programs of any state and error type. Java infers them from
 * where the program is used, which a chained call doesn't tell: in
 * {@code barrier.await().map(...)} they are inferred as {@code Object}. Pass the program to a
 * {@link Combine} helper instead, like {@code pipe(barrier.await(), _ -> ...)}, or give the
 * types, like {@code barrier.<Void, String>await().map(...)}.
 */
public final class CyclicBarrier {

  private final int parties;
  private final Ref<Generation> state;

  private CyclicBarrier(int parties) {
    this.parties = parties;
    this.state = Ref.of(Generation.next());
  }

  /**
   * Creates a barrier with the given number of participants.
   *
   * @param parties the number of participants required to trip the barrier
   * @return a new barrier
   * @throws IllegalArgumentException if {@code parties} is not positive
   */
  public static CyclicBarrier of(int parties) {
    if (parties <= 0) {
      throw new IllegalArgumentException("parties must be positive");
    }
    return new CyclicBarrier(parties);
  }

  /**
   * Creates a program that allocates a new barrier each time it is evaluated.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param parties the number of participants required to trip the barrier
   * @return a program that creates a fresh barrier when evaluated
   * @throws IllegalArgumentException if {@code parties} is not positive
   */
  public static <S, E> Program<S, E, CyclicBarrier> make(int parties) {
    return supply(() -> of(parties));
  }

  /**
   * Waits until all participants have arrived at the barrier.
   *
   * <p>If a participant is cancelled while waiting, like when its {@code timeout} expires, the
   * barrier is broken: the cancelled participant ends as cancelled, and the other waiting
   * participants fail with {@link BrokenBarrierException}.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a program that waits for the other participants
   * @throws BrokenBarrierException when evaluated, if the barrier is broken when this participant
   *     arrives, or while it waits, by the cancellation of another participant or by
   *     {@link #reset()}
   */
  public <S, E> Program<S, E, Unit> await() {
    return uncancelable(poll -> pipe(
        this.<S, E>arrive(),
        arrival -> switch (arrival) {
          case Arrival(var generation, _) when generation.broken() -> raise(BrokenBarrierException::new);
          case Arrival(var generation, var last) when last ->
              generation.signal().<S, E>complete(Signal.PASSED).discard();
          case Arrival(var generation, _) ->
              poll.apply(this.<S, E>awaitSignal(generation).onCancel(breakGeneration(generation)));
        }));
  }

  /**
   * Breaks the current generation, if it isn't broken yet, and starts a new one: the participants
   * waiting in the previous generation fail with {@link BrokenBarrierException}, and new
   * participants can use the barrier.
   *
   * <p>It's the way to use a broken barrier again. Resetting a barrier while participants are
   * waiting releases them with that exception: they aren't moved to the new generation.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a program that resets the barrier
   */
  public <S, E> Program<S, E, Unit> reset() {
    // uncancelable, so the waiting participants are always woken up once the generation is replaced
    return uncancelable(_ -> pipe(
        state.modify(current -> tuple(current, Generation.next())),
        previous -> previous.signal().<S, E>complete(Signal.BROKEN).discard()));
  }

  /**
   * Returns whether the barrier is broken, because a participant was cancelled while waiting. It
   * stays broken until it's {@linkplain #reset() reset}.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a program that returns whether the barrier is broken
   */
  public <S, E> Program<S, E, Boolean> isBroken() {
    return state.<S, E>get().map(Generation::broken);
  }

  /**
   * Returns the number of participants currently waiting in the generation.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a program that returns the number of waiting participants
   */
  public <S, E> Program<S, E, Integer> getWaiting() {
    return state.<S, E>get().map(current -> current.waiting());
  }

  /**
   * Returns the number of participants required to trip the barrier.
   *
   * @return the number of participants
   */
  public int getParties() {
    return parties;
  }

  private <S, E> Program<S, E, Arrival> arrive() {
    return state.modify(generation -> {
      if (generation.broken()) {
        // nobody can pass a broken barrier until it's reset
        return tuple(new Arrival(generation, false), generation);
      }

      int waiting = generation.waiting() + 1;

      if (waiting == parties) {
        // The last participant advances the barrier to a new generation.
        // The previous generation is signalled after this atomic transition.
        return tuple(new Arrival(generation, true), Generation.next());
      }

      return tuple(
          new Arrival(generation, false),
          new Generation(waiting, generation.signal(), false));
    });
  }

  private <S, E> Program<S, E, Unit> awaitSignal(Generation generation) {
    return pipe(
        generation.signal().get(),
        signal -> switch (signal) {
          case PASSED -> unit();
          case BROKEN -> raise(BrokenBarrierException::new);
        }
    );
  }

  /**
   * Breaks the generation only if it is still the current one, and it isn't broken yet. The
   * barrier stays broken, with the same generation, until it's reset.
   *
   * <p>The state transition and notification are uncancelable. This prevents
   * a generation from being marked as broken without waking its participants.
   */
  private <S> Program<S, Void, Unit> breakGeneration(Generation generation) {
    return pipe(
        state.modify(current -> {
          if (current.signal() == generation.signal() && !current.broken()) {
            return tuple(true, new Generation(0, current.signal(), true));
          }
          return tuple(false, current);
        }),
        branch(
            () -> generation.signal().<S, Void>complete(Signal.BROKEN).discard(),
            Program::<S, Void>unit)
    );
  }

  // Visible for testing.
  int waiting() {
    return state.current().waiting();
  }

  @Override
  public String toString() {
    // read right away: evaluating a program here would fail if the caller has been cancelled
    var current = state.current();
    return "CyclicBarrier[parties=%d, waiting=%d, broken=%s]".formatted(parties, current.waiting(), current.broken());
  }

  private record Generation(int waiting, Deferred<Signal> signal, boolean broken) {

    static Generation next() {
      return new Generation(0, Deferred.create(), false);
    }
  }

  private record Arrival(Generation generation, boolean last) {}

  private enum Signal {
    PASSED,
    BROKEN
  }

  /**
   * Exception thrown when a participant breaks a barrier generation.
   */
  public static final class BrokenBarrierException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception with the message "barrier generation was broken".
     */
    public BrokenBarrierException() {
      super("barrier generation was broken");
    }
  }
}
