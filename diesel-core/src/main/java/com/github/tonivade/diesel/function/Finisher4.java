/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.function;

// generated code
/**
 * A function of 4 values, used to combine the results of 4 programs, resources or
 * results, like in {@code zip} or {@code parZip}.
 *
 * @param <T0> the type of the value in position 0
 * @param <T1> the type of the value in position 1
 * @param <T2> the type of the value in position 2
 * @param <T3> the type of the value in position 3
 * @param <R> the type of the combined value
 */
@FunctionalInterface
public interface Finisher4<T0, T1, T2, T3, R> {

  /**
   * Combines the given values.
   *
   * @param t0 the value in position 0
   * @param t1 the value in position 1
   * @param t2 the value in position 2
   * @param t3 the value in position 3
   * @return the combined value
   */
  R apply(T0 t0, T1 t1, T2 t2, T3 t3);

  /**
   * Returns a finisher that keeps the first value and ignores the others.
   *
   * @param <T0> the type of the value in position 0
   * @param <T1> the type of the value in position 1
   * @param <T2> the type of the value in position 2
   * @param <T3> the type of the value in position 3
   * @return a finisher that returns the first value
   */
  static <T0, T1, T2, T3> Finisher4<T0, T1, T2, T3, T0> first() {
    return (t0, _, _, _) -> t0;
  }

  /**
   * Returns a finisher that keeps the last value and ignores the others.
   *
   * @param <T0> the type of the value in position 0
   * @param <T1> the type of the value in position 1
   * @param <T2> the type of the value in position 2
   * @param <T3> the type of the value in position 3
   * @return a finisher that returns the last value
   */
  static <T0, T1, T2, T3> Finisher4<T0, T1, T2, T3, T3> last() {
    return (_, _, _, t3) -> t3;
  }
}
