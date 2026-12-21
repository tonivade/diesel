/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.function;

// generated code
/**
 * A function of 9 values, used to combine the results of 9 programs, resources or
 * results, like in {@code zip} or {@code parZip}.
 *
 * @param <T0> the type of the value in position 0
 * @param <T1> the type of the value in position 1
 * @param <T2> the type of the value in position 2
 * @param <T3> the type of the value in position 3
 * @param <T4> the type of the value in position 4
 * @param <T5> the type of the value in position 5
 * @param <T6> the type of the value in position 6
 * @param <T7> the type of the value in position 7
 * @param <T8> the type of the value in position 8
 * @param <R> the type of the combined value
 */
@FunctionalInterface
public interface Finisher9<T0, T1, T2, T3, T4, T5, T6, T7, T8, R> {

  /**
   * Combines the given values.
   *
   * @param t0 the value in position 0
   * @param t1 the value in position 1
   * @param t2 the value in position 2
   * @param t3 the value in position 3
   * @param t4 the value in position 4
   * @param t5 the value in position 5
   * @param t6 the value in position 6
   * @param t7 the value in position 7
   * @param t8 the value in position 8
   * @return the combined value
   */
  R apply(T0 t0, T1 t1, T2 t2, T3 t3, T4 t4, T5 t5, T6 t6, T7 t7, T8 t8);

  /**
   * Returns a finisher that keeps the first value and ignores the others.
   *
   * @param <T0> the type of the value in position 0
   * @param <T1> the type of the value in position 1
   * @param <T2> the type of the value in position 2
   * @param <T3> the type of the value in position 3
   * @param <T4> the type of the value in position 4
   * @param <T5> the type of the value in position 5
   * @param <T6> the type of the value in position 6
   * @param <T7> the type of the value in position 7
   * @param <T8> the type of the value in position 8
   * @return a finisher that returns the first value
   */
  static <T0, T1, T2, T3, T4, T5, T6, T7, T8> Finisher9<T0, T1, T2, T3, T4, T5, T6, T7, T8, T0> first() {
    return (t0, _, _, _, _, _, _, _, _) -> t0;
  }

  /**
   * Returns a finisher that keeps the last value and ignores the others.
   *
   * @param <T0> the type of the value in position 0
   * @param <T1> the type of the value in position 1
   * @param <T2> the type of the value in position 2
   * @param <T3> the type of the value in position 3
   * @param <T4> the type of the value in position 4
   * @param <T5> the type of the value in position 5
   * @param <T6> the type of the value in position 6
   * @param <T7> the type of the value in position 7
   * @param <T8> the type of the value in position 8
   * @return a finisher that returns the last value
   */
  static <T0, T1, T2, T3, T4, T5, T6, T7, T8> Finisher9<T0, T1, T2, T3, T4, T5, T6, T7, T8, T8> last() {
    return (_, _, _, _, _, _, _, _, t8) -> t8;
  }
}
