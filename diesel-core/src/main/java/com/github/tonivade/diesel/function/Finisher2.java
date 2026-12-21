/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.function;

// generated code
/**
 * A function of 2 values, used to combine the results of 2 programs, resources or
 * results, like in {@code zip} or {@code parZip}.
 *
 * @param <T0> the type of the value in position 0
 * @param <T1> the type of the value in position 1
 * @param <R> the type of the combined value
 */
@FunctionalInterface
public interface Finisher2<T0, T1, R> {

  /**
   * Combines the given values.
   *
   * @param t0 the value in position 0
   * @param t1 the value in position 1
   * @return the combined value
   */
  R apply(T0 t0, T1 t1);

  /**
   * Returns a finisher that keeps the first value and ignores the other.
   *
   * @param <T0> the type of the value in position 0
   * @param <T1> the type of the value in position 1
   * @return a finisher that returns the first value
   */
  static <T0, T1> Finisher2<T0, T1, T0> first() {
    return (t0, _) -> t0;
  }

  /**
   * Returns a finisher that keeps the last value and ignores the other.
   *
   * @param <T0> the type of the value in position 0
   * @param <T1> the type of the value in position 1
   * @return a finisher that returns the last value
   */
  static <T0, T1> Finisher2<T0, T1, T1> last() {
    return (_, t1) -> t1;
  }
}
