/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Fatal.sneakyThrow;
import static java.util.function.Function.identity;
import com.github.tonivade.diesel.function.CheckedSupplier;
import com.github.tonivade.diesel.function.Finisher2;
import com.github.tonivade.diesel.function.Finisher3;
import com.github.tonivade.diesel.function.Finisher4;
import com.github.tonivade.diesel.function.Finisher5;
import com.github.tonivade.diesel.function.Finisher6;
import com.github.tonivade.diesel.function.Finisher7;
import com.github.tonivade.diesel.function.Finisher8;
import com.github.tonivade.diesel.function.Finisher9;
import java.util.Collection;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import org.pcollections.PSequence;
import org.pcollections.TreePVector;

/**
 * The Result type is used to represent a value that may or may not be present.
 * This type is useful for handling errors and exceptions in a more functional programming style.
 *
 * @param <F> The type of the failure value.
 * @param <S> The type of the success value.
 */
public sealed interface Result<F, S> {

  /**
   * Returns a result representing a successful operation with no meaningful value.
   *
   * @param <F> The type of the failure value.
   * @return A result representing a successful operation with no meaningful value.
   */
  @SuppressWarnings("unchecked")
  static <F> Result<F, Unit> unit() {
    return (Result<F, Unit>) Success.UNIT;
  }

  /**
   * Creates a new failure result.
   *
   * @param error The error value.
   * @param <F> The type of the failure value.
   * @param <S> The type of the success value.
   * @return A new failure result.
   */
  static <F, S> Result<F, S> failure(F error) {
    return new Failure<>(error);
  }

  /**
   * Creates a new success result.
   *
   * @param value The success value
   * @param <F> The type of the failure value.
   * @param <S> The type of the success value.
   * @return A new success result.
   */
  static <F, S> Result<F, S> success(S value) {
    return new Success<>(value);
  }

  /**
   * Attempts to execute the provided supplier and returns a result.
   * If the supplier throws a Throwable, a failure result is returned, except for a
   * {@link VirtualMachineError}, like an {@link OutOfMemoryError}, which is rethrown.
   * Otherwise, a success result is returned with the value from the supplier.
   *
   * <p>If the supplier throws an {@link InterruptedException}, the interrupted status of the
   * current thread is restored before returning the failure, so code that runs later on the same
   * thread can still see that it was interrupted.
   *
   * @param supplier The supplier to execute.
   * @param <S> The type of the success value.
   * @return A result representing the outcome of the supplier execution.
   */
  static <S> Result<Throwable, S> attempt(CheckedSupplier<? extends S> supplier) {
    try {
      return success(supplier.get());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return failure(e);
    } catch (Throwable e) {
      Fatal.rethrowIfFatal(e);
      return failure(e);
    }
  }

  // BEGIN GENERATED zip (generate.py, do not edit)
  /**
   * Combines the given results using the finisher function if all of them are successful.
   * <p>
   * If any of the results is a failure, the first failure by position is returned.
   *
   * @param r0 a result to combine
   * @param r1 a result to combine
   * @param finisher the function used to combine the results
   * @param <F> the type of the failure
   * @param <T0> the success type of {@code r0}
   * @param <T1> the success type of {@code r1}
   * @param <R> the type of the combined result
   * @return a new result with the combined result, or the first failure
   */
  static <F, T0, T1, R> Result<F, R> zip(
     Result<F, T0> r0,
     Result<F, T1> r1,
     Finisher2<T0, T1, R> finisher) {
    return r0.flatMap(_0 ->
      r1.map(_1 -> finisher.apply(_0, _1))
      );
  }

  /**
   * Combines the given results using the finisher function if all of them are successful.
   * <p>
   * If any of the results is a failure, the first failure by position is returned.
   *
   * @param r0 a result to combine
   * @param r1 a result to combine
   * @param r2 a result to combine
   * @param finisher the function used to combine the results
   * @param <F> the type of the failure
   * @param <T0> the success type of {@code r0}
   * @param <T1> the success type of {@code r1}
   * @param <T2> the success type of {@code r2}
   * @param <R> the type of the combined result
   * @return a new result with the combined result, or the first failure
   */
  static <F, T0, T1, T2, R> Result<F, R> zip(
     Result<F, T0> r0,
     Result<F, T1> r1,
     Result<F, T2> r2,
     Finisher3<T0, T1, T2, R> finisher) {
    return r0.flatMap(_0 ->
      r1.flatMap(_1 ->
      r2.map(_2 -> finisher.apply(_0, _1, _2))
      ));
  }

  /**
   * Combines the given results using the finisher function if all of them are successful.
   * <p>
   * If any of the results is a failure, the first failure by position is returned.
   *
   * @param r0 a result to combine
   * @param r1 a result to combine
   * @param r2 a result to combine
   * @param r3 a result to combine
   * @param finisher the function used to combine the results
   * @param <F> the type of the failure
   * @param <T0> the success type of {@code r0}
   * @param <T1> the success type of {@code r1}
   * @param <T2> the success type of {@code r2}
   * @param <T3> the success type of {@code r3}
   * @param <R> the type of the combined result
   * @return a new result with the combined result, or the first failure
   */
  static <F, T0, T1, T2, T3, R> Result<F, R> zip(
     Result<F, T0> r0,
     Result<F, T1> r1,
     Result<F, T2> r2,
     Result<F, T3> r3,
     Finisher4<T0, T1, T2, T3, R> finisher) {
    return r0.flatMap(_0 ->
      r1.flatMap(_1 ->
      r2.flatMap(_2 ->
      r3.map(_3 -> finisher.apply(_0, _1, _2, _3))
      )));
  }

  /**
   * Combines the given results using the finisher function if all of them are successful.
   * <p>
   * If any of the results is a failure, the first failure by position is returned.
   *
   * @param r0 a result to combine
   * @param r1 a result to combine
   * @param r2 a result to combine
   * @param r3 a result to combine
   * @param r4 a result to combine
   * @param finisher the function used to combine the results
   * @param <F> the type of the failure
   * @param <T0> the success type of {@code r0}
   * @param <T1> the success type of {@code r1}
   * @param <T2> the success type of {@code r2}
   * @param <T3> the success type of {@code r3}
   * @param <T4> the success type of {@code r4}
   * @param <R> the type of the combined result
   * @return a new result with the combined result, or the first failure
   */
  static <F, T0, T1, T2, T3, T4, R> Result<F, R> zip(
     Result<F, T0> r0,
     Result<F, T1> r1,
     Result<F, T2> r2,
     Result<F, T3> r3,
     Result<F, T4> r4,
     Finisher5<T0, T1, T2, T3, T4, R> finisher) {
    return r0.flatMap(_0 ->
      r1.flatMap(_1 ->
      r2.flatMap(_2 ->
      r3.flatMap(_3 ->
      r4.map(_4 -> finisher.apply(_0, _1, _2, _3, _4))
      ))));
  }

  /**
   * Combines the given results using the finisher function if all of them are successful.
   * <p>
   * If any of the results is a failure, the first failure by position is returned.
   *
   * @param r0 a result to combine
   * @param r1 a result to combine
   * @param r2 a result to combine
   * @param r3 a result to combine
   * @param r4 a result to combine
   * @param r5 a result to combine
   * @param finisher the function used to combine the results
   * @param <F> the type of the failure
   * @param <T0> the success type of {@code r0}
   * @param <T1> the success type of {@code r1}
   * @param <T2> the success type of {@code r2}
   * @param <T3> the success type of {@code r3}
   * @param <T4> the success type of {@code r4}
   * @param <T5> the success type of {@code r5}
   * @param <R> the type of the combined result
   * @return a new result with the combined result, or the first failure
   */
  static <F, T0, T1, T2, T3, T4, T5, R> Result<F, R> zip(
     Result<F, T0> r0,
     Result<F, T1> r1,
     Result<F, T2> r2,
     Result<F, T3> r3,
     Result<F, T4> r4,
     Result<F, T5> r5,
     Finisher6<T0, T1, T2, T3, T4, T5, R> finisher) {
    return r0.flatMap(_0 ->
      r1.flatMap(_1 ->
      r2.flatMap(_2 ->
      r3.flatMap(_3 ->
      r4.flatMap(_4 ->
      r5.map(_5 -> finisher.apply(_0, _1, _2, _3, _4, _5))
      )))));
  }

  /**
   * Combines the given results using the finisher function if all of them are successful.
   * <p>
   * If any of the results is a failure, the first failure by position is returned.
   *
   * @param r0 a result to combine
   * @param r1 a result to combine
   * @param r2 a result to combine
   * @param r3 a result to combine
   * @param r4 a result to combine
   * @param r5 a result to combine
   * @param r6 a result to combine
   * @param finisher the function used to combine the results
   * @param <F> the type of the failure
   * @param <T0> the success type of {@code r0}
   * @param <T1> the success type of {@code r1}
   * @param <T2> the success type of {@code r2}
   * @param <T3> the success type of {@code r3}
   * @param <T4> the success type of {@code r4}
   * @param <T5> the success type of {@code r5}
   * @param <T6> the success type of {@code r6}
   * @param <R> the type of the combined result
   * @return a new result with the combined result, or the first failure
   */
  static <F, T0, T1, T2, T3, T4, T5, T6, R> Result<F, R> zip(
     Result<F, T0> r0,
     Result<F, T1> r1,
     Result<F, T2> r2,
     Result<F, T3> r3,
     Result<F, T4> r4,
     Result<F, T5> r5,
     Result<F, T6> r6,
     Finisher7<T0, T1, T2, T3, T4, T5, T6, R> finisher) {
    return r0.flatMap(_0 ->
      r1.flatMap(_1 ->
      r2.flatMap(_2 ->
      r3.flatMap(_3 ->
      r4.flatMap(_4 ->
      r5.flatMap(_5 ->
      r6.map(_6 -> finisher.apply(_0, _1, _2, _3, _4, _5, _6))
      ))))));
  }

  /**
   * Combines the given results using the finisher function if all of them are successful.
   * <p>
   * If any of the results is a failure, the first failure by position is returned.
   *
   * @param r0 a result to combine
   * @param r1 a result to combine
   * @param r2 a result to combine
   * @param r3 a result to combine
   * @param r4 a result to combine
   * @param r5 a result to combine
   * @param r6 a result to combine
   * @param r7 a result to combine
   * @param finisher the function used to combine the results
   * @param <F> the type of the failure
   * @param <T0> the success type of {@code r0}
   * @param <T1> the success type of {@code r1}
   * @param <T2> the success type of {@code r2}
   * @param <T3> the success type of {@code r3}
   * @param <T4> the success type of {@code r4}
   * @param <T5> the success type of {@code r5}
   * @param <T6> the success type of {@code r6}
   * @param <T7> the success type of {@code r7}
   * @param <R> the type of the combined result
   * @return a new result with the combined result, or the first failure
   */
  static <F, T0, T1, T2, T3, T4, T5, T6, T7, R> Result<F, R> zip(
     Result<F, T0> r0,
     Result<F, T1> r1,
     Result<F, T2> r2,
     Result<F, T3> r3,
     Result<F, T4> r4,
     Result<F, T5> r5,
     Result<F, T6> r6,
     Result<F, T7> r7,
     Finisher8<T0, T1, T2, T3, T4, T5, T6, T7, R> finisher) {
    return r0.flatMap(_0 ->
      r1.flatMap(_1 ->
      r2.flatMap(_2 ->
      r3.flatMap(_3 ->
      r4.flatMap(_4 ->
      r5.flatMap(_5 ->
      r6.flatMap(_6 ->
      r7.map(_7 -> finisher.apply(_0, _1, _2, _3, _4, _5, _6, _7))
      )))))));
  }

  /**
   * Combines the given results using the finisher function if all of them are successful.
   * <p>
   * If any of the results is a failure, the first failure by position is returned.
   *
   * @param r0 a result to combine
   * @param r1 a result to combine
   * @param r2 a result to combine
   * @param r3 a result to combine
   * @param r4 a result to combine
   * @param r5 a result to combine
   * @param r6 a result to combine
   * @param r7 a result to combine
   * @param r8 a result to combine
   * @param finisher the function used to combine the results
   * @param <F> the type of the failure
   * @param <T0> the success type of {@code r0}
   * @param <T1> the success type of {@code r1}
   * @param <T2> the success type of {@code r2}
   * @param <T3> the success type of {@code r3}
   * @param <T4> the success type of {@code r4}
   * @param <T5> the success type of {@code r5}
   * @param <T6> the success type of {@code r6}
   * @param <T7> the success type of {@code r7}
   * @param <T8> the success type of {@code r8}
   * @param <R> the type of the combined result
   * @return a new result with the combined result, or the first failure
   */
  static <F, T0, T1, T2, T3, T4, T5, T6, T7, T8, R> Result<F, R> zip(
     Result<F, T0> r0,
     Result<F, T1> r1,
     Result<F, T2> r2,
     Result<F, T3> r3,
     Result<F, T4> r4,
     Result<F, T5> r5,
     Result<F, T6> r6,
     Result<F, T7> r7,
     Result<F, T8> r8,
     Finisher9<T0, T1, T2, T3, T4, T5, T6, T7, T8, R> finisher) {
    return r0.flatMap(_0 ->
      r1.flatMap(_1 ->
      r2.flatMap(_2 ->
      r3.flatMap(_3 ->
      r4.flatMap(_4 ->
      r5.flatMap(_5 ->
      r6.flatMap(_6 ->
      r7.flatMap(_7 ->
      r8.map(_8 -> finisher.apply(_0, _1, _2, _3, _4, _5, _6, _7, _8))
      ))))))));
  }
  // END GENERATED zip

  /**
   * A record representing a failure result.
   *
   * @param error The failure value.
   * @param <F> The type of the failure value.
   * @param <S> The type of the success value.
   */
  record Failure<F, S>(F error) implements Result<F, S> {

    /**
     * Creates a failure, rejecting null.
     *
     * @param error the failure value
     * @throws NullPointerException if the value is {@code null}
     */
    public Failure {
      Objects.requireNonNull(error);
    }
  }

  /**
   * A record representing a success result.
   *
   * @param value The success value
   * @param <F> The type of the failure value.
   * @param <S> The type of the success value.
   */
  record Success<F, S>(S value) implements Result<F, S> {

    // not a constant of Result: initializing Result would initialize Success, which needs Result
    // initialized first, and two threads starting from each side would wait for each other forever
    private static final Result<?, Unit> UNIT = new Success<>(Unit.unit());

    /**
     * Creates a success, rejecting null.
     *
     * @param value the success value
     * @throws NullPointerException if the value is {@code null}
     */
    public Success {
      Objects.requireNonNull(value);
    }
  }

  /**
   * Maps the success value of this result using the provided mapper function.
   *
   * @param mapper The function used to map the success value.
   * @param <R> The type of the mapped success value.
   * @return A new result with the mapped success value.
   */
  @SuppressWarnings("unchecked")
  default <R> Result<F, R> map(Function<? super S, ? extends R> mapper) {
    return switch (this) {
      case Failure<F, S> _ -> (Result<F, R>) this;
      case Success<F, S>(S value) -> success(mapper.apply(value));
    };
  }

  /**
   * Maps the failure value of this result using the provided mapper function.
   *
   * @param mapper The function used to map the failure value.
   * @param <R> The type of the mapped failure value.
   * @return A new result with the mapped failure value.
   */
  @SuppressWarnings("unchecked")
  default <R> Result<R, S> mapError(Function<? super F, ? extends R> mapper) {
    return switch (this) {
      case Failure<F, S>(F error) -> failure(mapper.apply(error));
      case Success<F, S> _ -> (Result<R, S>) this;
    };
  }

  /**
   * Maps the failure value or the success value of this result, whichever it holds.
   *
   * @param onFailure The function used to map the failure value.
   * @param onSuccess The function used to map the success value.
   * @param <E> The type of the mapped failure value.
   * @param <R> The type of the mapped success value.
   * @return A new result with the mapped value.
   */
  default <E, R> Result<E, R> bimap(
      Function<? super F, ? extends E> onFailure, Function<? super S, ? extends R> onSuccess) {
    return fold(onFailure.andThen(Result::failure), onSuccess.andThen(Result::success));
  }

  /**
   * Maps the success value of this result using the provided mapper function and returns a new result.
   *
   * @param mapper The function used to map the success value.
   * @param <R> The type of the mapped success value.
   * @return A new result with the mapped success value.
   */
  @SuppressWarnings("unchecked")
  default <R> Result<F, R> flatMap(Function<? super S, ? extends Result<F, R>> mapper) {
    return fold(
        _ -> (Result<F, R>) this,
        value -> mapper.apply(value)
    );
  }

  /**
   * Maps the failure value of this result using the provided mapper function and returns a new result.
   *
   * @param mapper The function used to map the failure value.
   * @param <R> The type of the mapped failure value.
   * @return A new result with the mapped failure value.
   */
  @SuppressWarnings("unchecked")
  default <R> Result<R, S> flatMapError(Function<? super F, ? extends Result<R, S>> mapper) {
    return fold(
        error -> mapper.apply(error),
        _ -> (Result<R, S>) this
    );
  }

  /**
   * Folds the result into a single value using the provided functions.
   *
   * @param onFailure The function used to handle the failure value.
   * @param onSuccess The function used to handle the success value.
   * @param <R> The type of the folded value.
   * @return The folded value.
   */
  default <R> R fold(Function<? super F, ? extends R> onFailure, Function<? super S, ? extends R> onSuccess) {
    return switch (this) {
      case Failure<F, S>(F error) -> onFailure.apply(error);
      case Success<F, S>(S value) -> onSuccess.apply(value);
    };
  }

  /**
   * Converts this result to an Optional.
   *
   * @return An Optional containing the success value if present, or empty if this is a failure.
   */
  default Optional<S> toOptional() {
    return fold(_ -> Optional.empty(), Optional::of);
  }

  /**
   * Converts this result to a Stream.
   *
   * @return A Stream containing the success value if present, or an empty Stream if this is a failure.
   */
  default Stream<S> toStream() {
    return toOptional().stream();
  }

  /**
   * Returns the success value of this result, throwing a NoSuchElementException if this is a failure.
   *
   * <p>The exception has the error in its message and, if the error is a {@link Throwable}, also as its cause.
   *
   * @return The success value of this result.
   * @throws NoSuchElementException If this is a failure.
   */
  default S getOrElseThrow() {
    return getOrElseThrow(error -> new NoSuchElementException(
        "result is a failure: " + error, error instanceof Throwable cause ? cause : null));
  }

  /**
   * Returns the success value of this result, throwing an exception if this is a failure.
   *
   * @param mapper The function used to map the failure value to an exception.
   * @return The success value of this result.
   */
  default S getOrElseThrow(Function<? super F, ? extends Throwable> mapper) {
    return fold(error -> sneakyThrow(mapper.apply(error)), identity());
  }

  /**
   * Sequences a collection of results into a single result containing a collection of success values.
   *
   * @param values The collection of results to sequence.
   * @param <F> The type of the failure value.
   * @param <S> The type of the success value.
   * @return A result containing a collection of success values, or a failure if any result is a failure.
   */
  static <F, S> Result<F, Collection<S>> sequence(Collection<Result<F, S>> values) {
    return traverse(values, identity());
  }

  /**
   * Traverses a collection of values, applying a mapper function to each value and collecting the results.
   *
   * @param values The collection of values to traverse.
   * @param mapper The function used to map each value to a result.
   * @param <F> The type of the failure value.
   * @param <S> The type of the input values.
   * @param <R> The type of the mapped success values.
   * @return A result containing a collection of mapped success values, or a failure if any mapping fails.
   */
  static <F, S, R> Result<F, Collection<R>> traverse(Collection<S> values, Function<S, Result<F, R>> mapper) {
    Result<F, PSequence<R>> acc = success(TreePVector.empty());
    for (S s : values) {
      acc = append(acc, mapper.apply(s));
    }
    return acc.map(identity());
  }

  private static <F, R> Result<F, PSequence<R>> append(Result<F, PSequence<R>> acc, Result<F, R> value) {
    return zip(acc, value, PSequence::plus);
  }
}
