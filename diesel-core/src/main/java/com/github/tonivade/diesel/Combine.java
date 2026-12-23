/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.suspend;
import static com.github.tonivade.diesel.Program.uncancelable;
import static com.github.tonivade.diesel.Program.unit;
import static java.util.Objects.requireNonNull;
import static java.util.function.Function.identity;

import com.github.tonivade.diesel.Program.Poll;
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
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.pcollections.PVector;
import org.pcollections.TreePVector;

/**
 * Sequential combinators to compose {@link Program}s.
 */
public final class Combine {

  private Combine() {}

  // BEGIN GENERATED pipe (generate.py, do not edit)
  /**
   * Executes the given program and passes its result to the next function, which returns
   * the next program to execute, and so on, returning the result of the last one.
   * <p>
   * Equivalent to chaining {@code flatMap} calls. The execution stops at the first program that
   * fails, and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that receives the result of the previous step and returns the next program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1> Program<S, E, T1> pipe(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends Program<S, E, T1>> p1) {
    return p0.flatMap(p1);
  }

  /**
   * Executes the given program and passes its result to the next function, which returns
   * the next program to execute, and so on, returning the result of the last one.
   * <p>
   * Equivalent to chaining {@code flatMap} calls. The execution stops at the first program that
   * fails, and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that receives the result of the previous step and returns the next program
   * @param p2 the function that receives the result of the previous step and returns the next program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2> Program<S, E, T2> pipe(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends Program<S, E, T1>> p1,
      Function<? super T1, ? extends Program<S, E, T2>> p2) {
    return p0.flatMap(p1).flatMap(p2);
  }

  /**
   * Executes the given program and passes its result to the next function, which returns
   * the next program to execute, and so on, returning the result of the last one.
   * <p>
   * Equivalent to chaining {@code flatMap} calls. The execution stops at the first program that
   * fails, and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that receives the result of the previous step and returns the next program
   * @param p2 the function that receives the result of the previous step and returns the next program
   * @param p3 the function that receives the result of the previous step and returns the next program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @param <T3> the result type of step {@code p3}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2, T3> Program<S, E, T3> pipe(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends Program<S, E, T1>> p1,
      Function<? super T1, ? extends Program<S, E, T2>> p2,
      Function<? super T2, ? extends Program<S, E, T3>> p3) {
    return p0.flatMap(p1).flatMap(p2).flatMap(p3);
  }

  /**
   * Executes the given program and passes its result to the next function, which returns
   * the next program to execute, and so on, returning the result of the last one.
   * <p>
   * Equivalent to chaining {@code flatMap} calls. The execution stops at the first program that
   * fails, and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that receives the result of the previous step and returns the next program
   * @param p2 the function that receives the result of the previous step and returns the next program
   * @param p3 the function that receives the result of the previous step and returns the next program
   * @param p4 the function that receives the result of the previous step and returns the next program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @param <T3> the result type of step {@code p3}
   * @param <T4> the result type of step {@code p4}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2, T3, T4> Program<S, E, T4> pipe(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends Program<S, E, T1>> p1,
      Function<? super T1, ? extends Program<S, E, T2>> p2,
      Function<? super T2, ? extends Program<S, E, T3>> p3,
      Function<? super T3, ? extends Program<S, E, T4>> p4) {
    return p0.flatMap(p1).flatMap(p2).flatMap(p3).flatMap(p4);
  }

  /**
   * Executes the given program and passes its result to the next function, which returns
   * the next program to execute, and so on, returning the result of the last one.
   * <p>
   * Equivalent to chaining {@code flatMap} calls. The execution stops at the first program that
   * fails, and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that receives the result of the previous step and returns the next program
   * @param p2 the function that receives the result of the previous step and returns the next program
   * @param p3 the function that receives the result of the previous step and returns the next program
   * @param p4 the function that receives the result of the previous step and returns the next program
   * @param p5 the function that receives the result of the previous step and returns the next program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @param <T3> the result type of step {@code p3}
   * @param <T4> the result type of step {@code p4}
   * @param <T5> the result type of step {@code p5}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2, T3, T4, T5> Program<S, E, T5> pipe(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends Program<S, E, T1>> p1,
      Function<? super T1, ? extends Program<S, E, T2>> p2,
      Function<? super T2, ? extends Program<S, E, T3>> p3,
      Function<? super T3, ? extends Program<S, E, T4>> p4,
      Function<? super T4, ? extends Program<S, E, T5>> p5) {
    return p0.flatMap(p1).flatMap(p2).flatMap(p3).flatMap(p4).flatMap(p5);
  }

  /**
   * Executes the given program and passes its result to the next function, which returns
   * the next program to execute, and so on, returning the result of the last one.
   * <p>
   * Equivalent to chaining {@code flatMap} calls. The execution stops at the first program that
   * fails, and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that receives the result of the previous step and returns the next program
   * @param p2 the function that receives the result of the previous step and returns the next program
   * @param p3 the function that receives the result of the previous step and returns the next program
   * @param p4 the function that receives the result of the previous step and returns the next program
   * @param p5 the function that receives the result of the previous step and returns the next program
   * @param p6 the function that receives the result of the previous step and returns the next program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @param <T3> the result type of step {@code p3}
   * @param <T4> the result type of step {@code p4}
   * @param <T5> the result type of step {@code p5}
   * @param <T6> the result type of step {@code p6}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6> Program<S, E, T6> pipe(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends Program<S, E, T1>> p1,
      Function<? super T1, ? extends Program<S, E, T2>> p2,
      Function<? super T2, ? extends Program<S, E, T3>> p3,
      Function<? super T3, ? extends Program<S, E, T4>> p4,
      Function<? super T4, ? extends Program<S, E, T5>> p5,
      Function<? super T5, ? extends Program<S, E, T6>> p6) {
    return p0.flatMap(p1).flatMap(p2).flatMap(p3).flatMap(p4).flatMap(p5).flatMap(p6);
  }

  /**
   * Executes the given program and passes its result to the next function, which returns
   * the next program to execute, and so on, returning the result of the last one.
   * <p>
   * Equivalent to chaining {@code flatMap} calls. The execution stops at the first program that
   * fails, and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that receives the result of the previous step and returns the next program
   * @param p2 the function that receives the result of the previous step and returns the next program
   * @param p3 the function that receives the result of the previous step and returns the next program
   * @param p4 the function that receives the result of the previous step and returns the next program
   * @param p5 the function that receives the result of the previous step and returns the next program
   * @param p6 the function that receives the result of the previous step and returns the next program
   * @param p7 the function that receives the result of the previous step and returns the next program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @param <T3> the result type of step {@code p3}
   * @param <T4> the result type of step {@code p4}
   * @param <T5> the result type of step {@code p5}
   * @param <T6> the result type of step {@code p6}
   * @param <T7> the result type of step {@code p7}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7> Program<S, E, T7> pipe(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends Program<S, E, T1>> p1,
      Function<? super T1, ? extends Program<S, E, T2>> p2,
      Function<? super T2, ? extends Program<S, E, T3>> p3,
      Function<? super T3, ? extends Program<S, E, T4>> p4,
      Function<? super T4, ? extends Program<S, E, T5>> p5,
      Function<? super T5, ? extends Program<S, E, T6>> p6,
      Function<? super T6, ? extends Program<S, E, T7>> p7) {
    return p0.flatMap(p1).flatMap(p2).flatMap(p3).flatMap(p4).flatMap(p5).flatMap(p6).flatMap(p7);
  }

  /**
   * Executes the given program and passes its result to the next function, which returns
   * the next program to execute, and so on, returning the result of the last one.
   * <p>
   * Equivalent to chaining {@code flatMap} calls. The execution stops at the first program that
   * fails, and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that receives the result of the previous step and returns the next program
   * @param p2 the function that receives the result of the previous step and returns the next program
   * @param p3 the function that receives the result of the previous step and returns the next program
   * @param p4 the function that receives the result of the previous step and returns the next program
   * @param p5 the function that receives the result of the previous step and returns the next program
   * @param p6 the function that receives the result of the previous step and returns the next program
   * @param p7 the function that receives the result of the previous step and returns the next program
   * @param p8 the function that receives the result of the previous step and returns the next program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @param <T3> the result type of step {@code p3}
   * @param <T4> the result type of step {@code p4}
   * @param <T5> the result type of step {@code p5}
   * @param <T6> the result type of step {@code p6}
   * @param <T7> the result type of step {@code p7}
   * @param <T8> the result type of step {@code p8}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, T8> Program<S, E, T8> pipe(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends Program<S, E, T1>> p1,
      Function<? super T1, ? extends Program<S, E, T2>> p2,
      Function<? super T2, ? extends Program<S, E, T3>> p3,
      Function<? super T3, ? extends Program<S, E, T4>> p4,
      Function<? super T4, ? extends Program<S, E, T5>> p5,
      Function<? super T5, ? extends Program<S, E, T6>> p6,
      Function<? super T6, ? extends Program<S, E, T7>> p7,
      Function<? super T7, ? extends Program<S, E, T8>> p8) {
    return p0.flatMap(p1).flatMap(p2).flatMap(p3).flatMap(p4).flatMap(p5).flatMap(p6).flatMap(p7).flatMap(p8);
  }
  // END GENERATED pipe

  // BEGIN GENERATED chain (generate.py, do not edit)
  /**
   * Executes the given program and transforms its result by applying the given functions
   * in order, each one receiving the result of the previous one.
   * <p>
   * Equivalent to chaining {@code map} calls. If the program fails, the functions are not applied
   * and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that transforms the result of the previous step
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1> Program<S, E, T1> chain(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends T1> p1) {
    return p0.map(p1);
  }

  /**
   * Executes the given program and transforms its result by applying the given functions
   * in order, each one receiving the result of the previous one.
   * <p>
   * Equivalent to chaining {@code map} calls. If the program fails, the functions are not applied
   * and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that transforms the result of the previous step
   * @param p2 the function that transforms the result of the previous step
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2> Program<S, E, T2> chain(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends T1> p1,
      Function<? super T1, ? extends T2> p2) {
    return p0.map(p1).map(p2);
  }

  /**
   * Executes the given program and transforms its result by applying the given functions
   * in order, each one receiving the result of the previous one.
   * <p>
   * Equivalent to chaining {@code map} calls. If the program fails, the functions are not applied
   * and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that transforms the result of the previous step
   * @param p2 the function that transforms the result of the previous step
   * @param p3 the function that transforms the result of the previous step
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @param <T3> the result type of step {@code p3}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2, T3> Program<S, E, T3> chain(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends T1> p1,
      Function<? super T1, ? extends T2> p2,
      Function<? super T2, ? extends T3> p3) {
    return p0.map(p1).map(p2).map(p3);
  }

  /**
   * Executes the given program and transforms its result by applying the given functions
   * in order, each one receiving the result of the previous one.
   * <p>
   * Equivalent to chaining {@code map} calls. If the program fails, the functions are not applied
   * and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that transforms the result of the previous step
   * @param p2 the function that transforms the result of the previous step
   * @param p3 the function that transforms the result of the previous step
   * @param p4 the function that transforms the result of the previous step
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @param <T3> the result type of step {@code p3}
   * @param <T4> the result type of step {@code p4}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2, T3, T4> Program<S, E, T4> chain(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends T1> p1,
      Function<? super T1, ? extends T2> p2,
      Function<? super T2, ? extends T3> p3,
      Function<? super T3, ? extends T4> p4) {
    return p0.map(p1).map(p2).map(p3).map(p4);
  }

  /**
   * Executes the given program and transforms its result by applying the given functions
   * in order, each one receiving the result of the previous one.
   * <p>
   * Equivalent to chaining {@code map} calls. If the program fails, the functions are not applied
   * and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that transforms the result of the previous step
   * @param p2 the function that transforms the result of the previous step
   * @param p3 the function that transforms the result of the previous step
   * @param p4 the function that transforms the result of the previous step
   * @param p5 the function that transforms the result of the previous step
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @param <T3> the result type of step {@code p3}
   * @param <T4> the result type of step {@code p4}
   * @param <T5> the result type of step {@code p5}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2, T3, T4, T5> Program<S, E, T5> chain(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends T1> p1,
      Function<? super T1, ? extends T2> p2,
      Function<? super T2, ? extends T3> p3,
      Function<? super T3, ? extends T4> p4,
      Function<? super T4, ? extends T5> p5) {
    return p0.map(p1).map(p2).map(p3).map(p4).map(p5);
  }

  /**
   * Executes the given program and transforms its result by applying the given functions
   * in order, each one receiving the result of the previous one.
   * <p>
   * Equivalent to chaining {@code map} calls. If the program fails, the functions are not applied
   * and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that transforms the result of the previous step
   * @param p2 the function that transforms the result of the previous step
   * @param p3 the function that transforms the result of the previous step
   * @param p4 the function that transforms the result of the previous step
   * @param p5 the function that transforms the result of the previous step
   * @param p6 the function that transforms the result of the previous step
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @param <T3> the result type of step {@code p3}
   * @param <T4> the result type of step {@code p4}
   * @param <T5> the result type of step {@code p5}
   * @param <T6> the result type of step {@code p6}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6> Program<S, E, T6> chain(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends T1> p1,
      Function<? super T1, ? extends T2> p2,
      Function<? super T2, ? extends T3> p3,
      Function<? super T3, ? extends T4> p4,
      Function<? super T4, ? extends T5> p5,
      Function<? super T5, ? extends T6> p6) {
    return p0.map(p1).map(p2).map(p3).map(p4).map(p5).map(p6);
  }

  /**
   * Executes the given program and transforms its result by applying the given functions
   * in order, each one receiving the result of the previous one.
   * <p>
   * Equivalent to chaining {@code map} calls. If the program fails, the functions are not applied
   * and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that transforms the result of the previous step
   * @param p2 the function that transforms the result of the previous step
   * @param p3 the function that transforms the result of the previous step
   * @param p4 the function that transforms the result of the previous step
   * @param p5 the function that transforms the result of the previous step
   * @param p6 the function that transforms the result of the previous step
   * @param p7 the function that transforms the result of the previous step
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @param <T3> the result type of step {@code p3}
   * @param <T4> the result type of step {@code p4}
   * @param <T5> the result type of step {@code p5}
   * @param <T6> the result type of step {@code p6}
   * @param <T7> the result type of step {@code p7}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7> Program<S, E, T7> chain(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends T1> p1,
      Function<? super T1, ? extends T2> p2,
      Function<? super T2, ? extends T3> p3,
      Function<? super T3, ? extends T4> p4,
      Function<? super T4, ? extends T5> p5,
      Function<? super T5, ? extends T6> p6,
      Function<? super T6, ? extends T7> p7) {
    return p0.map(p1).map(p2).map(p3).map(p4).map(p5).map(p6).map(p7);
  }

  /**
   * Executes the given program and transforms its result by applying the given functions
   * in order, each one receiving the result of the previous one.
   * <p>
   * Equivalent to chaining {@code map} calls. If the program fails, the functions are not applied
   * and the resulting program fails with that error.
   *
   * @param p0 the program to execute first
   * @param p1 the function that transforms the result of the previous step
   * @param p2 the function that transforms the result of the previous step
   * @param p3 the function that transforms the result of the previous step
   * @param p4 the function that transforms the result of the previous step
   * @param p5 the function that transforms the result of the previous step
   * @param p6 the function that transforms the result of the previous step
   * @param p7 the function that transforms the result of the previous step
   * @param p8 the function that transforms the result of the previous step
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the result type of {@code p0}
   * @param <T1> the result type of step {@code p1}
   * @param <T2> the result type of step {@code p2}
   * @param <T3> the result type of step {@code p3}
   * @param <T4> the result type of step {@code p4}
   * @param <T5> the result type of step {@code p5}
   * @param <T6> the result type of step {@code p6}
   * @param <T7> the result type of step {@code p7}
   * @param <T8> the result type of step {@code p8}
   * @return a new program with the result of the last step
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, T8> Program<S, E, T8> chain(
      Program<S, E, T0> p0,
      Function<? super T0, ? extends T1> p1,
      Function<? super T1, ? extends T2> p2,
      Function<? super T2, ? extends T3> p3,
      Function<? super T3, ? extends T4> p4,
      Function<? super T4, ? extends T5> p5,
      Function<? super T5, ? extends T6> p6,
      Function<? super T6, ? extends T7> p7,
      Function<? super T7, ? extends T8> p8) {
    return p0.map(p1).map(p2).map(p3).map(p4).map(p5).map(p6).map(p7).map(p8);
  }
  // END GENERATED chain

  // BEGIN GENERATED zip (generate.py, do not edit)
  /**
   * Executes the given programs sequentially and combines their results using the finisher function.
   * <p>
   * The execution stops at the first program that fails, and the resulting program fails with
   * that error. The programs after it are not executed.
   *
   * @param p0 a program to combine
   * @param p1 a program to combine
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the success type of {@code p0}
   * @param <T1> the success type of {@code p1}
   * @param <R> the type of the combined result
   * @return a new program with the combined result, or the first failure
   */
  public static <S, E, T0, T1, R> Program<S, E, R> zip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Finisher2<T0, T1, R> finisher) {
    return p0.flatMap(_0 -> p1.map(_1 -> finisher.apply(_0, _1)));
  }

  /**
   * Executes the given programs sequentially and combines their results using the finisher function.
   * <p>
   * The execution stops at the first program that fails, and the resulting program fails with
   * that error. The programs after it are not executed.
   *
   * @param p0 a program to combine
   * @param p1 a program to combine
   * @param p2 a program to combine
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the success type of {@code p0}
   * @param <T1> the success type of {@code p1}
   * @param <T2> the success type of {@code p2}
   * @param <R> the type of the combined result
   * @return a new program with the combined result, or the first failure
   */
  public static <S, E, T0, T1, T2, R> Program<S, E, R> zip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Finisher3<T0, T1, T2, R> finisher) {
    return p0.flatMap(_0 -> p1.flatMap(_1 -> p2.map(_2 -> finisher.apply(_0, _1, _2))));
  }

  /**
   * Executes the given programs sequentially and combines their results using the finisher function.
   * <p>
   * The execution stops at the first program that fails, and the resulting program fails with
   * that error. The programs after it are not executed.
   *
   * @param p0 a program to combine
   * @param p1 a program to combine
   * @param p2 a program to combine
   * @param p3 a program to combine
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the success type of {@code p0}
   * @param <T1> the success type of {@code p1}
   * @param <T2> the success type of {@code p2}
   * @param <T3> the success type of {@code p3}
   * @param <R> the type of the combined result
   * @return a new program with the combined result, or the first failure
   */
  public static <S, E, T0, T1, T2, T3, R> Program<S, E, R> zip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Finisher4<T0, T1, T2, T3, R> finisher) {
    return p0.flatMap(_0 ->
        p1.flatMap(_1 ->
        p2.flatMap(_2 ->
        p3.map(_3 -> finisher.apply(_0, _1, _2, _3)))));
  }

  /**
   * Executes the given programs sequentially and combines their results using the finisher function.
   * <p>
   * The execution stops at the first program that fails, and the resulting program fails with
   * that error. The programs after it are not executed.
   *
   * @param p0 a program to combine
   * @param p1 a program to combine
   * @param p2 a program to combine
   * @param p3 a program to combine
   * @param p4 a program to combine
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the success type of {@code p0}
   * @param <T1> the success type of {@code p1}
   * @param <T2> the success type of {@code p2}
   * @param <T3> the success type of {@code p3}
   * @param <T4> the success type of {@code p4}
   * @param <R> the type of the combined result
   * @return a new program with the combined result, or the first failure
   */
  public static <S, E, T0, T1, T2, T3, T4, R> Program<S, E, R> zip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Finisher5<T0, T1, T2, T3, T4, R> finisher) {
    return p0.flatMap(_0 ->
        p1.flatMap(_1 ->
        p2.flatMap(_2 ->
        p3.flatMap(_3 ->
        p4.map(_4 -> finisher.apply(_0, _1, _2, _3, _4))))));
  }

  /**
   * Executes the given programs sequentially and combines their results using the finisher function.
   * <p>
   * The execution stops at the first program that fails, and the resulting program fails with
   * that error. The programs after it are not executed.
   *
   * @param p0 a program to combine
   * @param p1 a program to combine
   * @param p2 a program to combine
   * @param p3 a program to combine
   * @param p4 a program to combine
   * @param p5 a program to combine
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the success type of {@code p0}
   * @param <T1> the success type of {@code p1}
   * @param <T2> the success type of {@code p2}
   * @param <T3> the success type of {@code p3}
   * @param <T4> the success type of {@code p4}
   * @param <T5> the success type of {@code p5}
   * @param <R> the type of the combined result
   * @return a new program with the combined result, or the first failure
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, R> Program<S, E, R> zip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Program<S, E, T5> p5,
      Finisher6<T0, T1, T2, T3, T4, T5, R> finisher) {
    return p0.flatMap(_0 ->
        p1.flatMap(_1 ->
        p2.flatMap(_2 ->
        p3.flatMap(_3 ->
        p4.flatMap(_4 ->
        p5.map(_5 -> finisher.apply(_0, _1, _2, _3, _4, _5)))))));
  }

  /**
   * Executes the given programs sequentially and combines their results using the finisher function.
   * <p>
   * The execution stops at the first program that fails, and the resulting program fails with
   * that error. The programs after it are not executed.
   *
   * @param p0 a program to combine
   * @param p1 a program to combine
   * @param p2 a program to combine
   * @param p3 a program to combine
   * @param p4 a program to combine
   * @param p5 a program to combine
   * @param p6 a program to combine
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the success type of {@code p0}
   * @param <T1> the success type of {@code p1}
   * @param <T2> the success type of {@code p2}
   * @param <T3> the success type of {@code p3}
   * @param <T4> the success type of {@code p4}
   * @param <T5> the success type of {@code p5}
   * @param <T6> the success type of {@code p6}
   * @param <R> the type of the combined result
   * @return a new program with the combined result, or the first failure
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, R> Program<S, E, R> zip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Program<S, E, T5> p5,
      Program<S, E, T6> p6,
      Finisher7<T0, T1, T2, T3, T4, T5, T6, R> finisher) {
    return p0.flatMap(_0 ->
        p1.flatMap(_1 ->
        p2.flatMap(_2 ->
        p3.flatMap(_3 ->
        p4.flatMap(_4 ->
        p5.flatMap(_5 ->
        p6.map(_6 -> finisher.apply(_0, _1, _2, _3, _4, _5, _6))))))));
  }

  /**
   * Executes the given programs sequentially and combines their results using the finisher function.
   * <p>
   * The execution stops at the first program that fails, and the resulting program fails with
   * that error. The programs after it are not executed.
   *
   * @param p0 a program to combine
   * @param p1 a program to combine
   * @param p2 a program to combine
   * @param p3 a program to combine
   * @param p4 a program to combine
   * @param p5 a program to combine
   * @param p6 a program to combine
   * @param p7 a program to combine
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the success type of {@code p0}
   * @param <T1> the success type of {@code p1}
   * @param <T2> the success type of {@code p2}
   * @param <T3> the success type of {@code p3}
   * @param <T4> the success type of {@code p4}
   * @param <T5> the success type of {@code p5}
   * @param <T6> the success type of {@code p6}
   * @param <T7> the success type of {@code p7}
   * @param <R> the type of the combined result
   * @return a new program with the combined result, or the first failure
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, R> Program<S, E, R> zip(
      Program<S, E, T0> p0,
      Program<S, E, T1> p1,
      Program<S, E, T2> p2,
      Program<S, E, T3> p3,
      Program<S, E, T4> p4,
      Program<S, E, T5> p5,
      Program<S, E, T6> p6,
      Program<S, E, T7> p7,
      Finisher8<T0, T1, T2, T3, T4, T5, T6, T7, R> finisher) {
    return p0.flatMap(_0 ->
        p1.flatMap(_1 ->
        p2.flatMap(_2 ->
        p3.flatMap(_3 ->
        p4.flatMap(_4 ->
        p5.flatMap(_5 ->
        p6.flatMap(_6 ->
        p7.map(_7 -> finisher.apply(_0, _1, _2, _3, _4, _5, _6, _7)))))))));
  }

  /**
   * Executes the given programs sequentially and combines their results using the finisher function.
   * <p>
   * The execution stops at the first program that fails, and the resulting program fails with
   * that error. The programs after it are not executed.
   *
   * @param p0 a program to combine
   * @param p1 a program to combine
   * @param p2 a program to combine
   * @param p3 a program to combine
   * @param p4 a program to combine
   * @param p5 a program to combine
   * @param p6 a program to combine
   * @param p7 a program to combine
   * @param p8 a program to combine
   * @param finisher the function used to combine the results
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the success type of {@code p0}
   * @param <T1> the success type of {@code p1}
   * @param <T2> the success type of {@code p2}
   * @param <T3> the success type of {@code p3}
   * @param <T4> the success type of {@code p4}
   * @param <T5> the success type of {@code p5}
   * @param <T6> the success type of {@code p6}
   * @param <T7> the success type of {@code p7}
   * @param <T8> the success type of {@code p8}
   * @param <R> the type of the combined result
   * @return a new program with the combined result, or the first failure
   */
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, T8, R> Program<S, E, R> zip(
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
    return p0.flatMap(_0 ->
        p1.flatMap(_1 ->
        p2.flatMap(_2 ->
        p3.flatMap(_3 ->
        p4.flatMap(_4 ->
        p5.flatMap(_5 ->
        p6.flatMap(_6 ->
        p7.flatMap(_7 ->
        p8.map(_8 -> finisher.apply(_0, _1, _2, _3, _4, _5, _6, _7, _8))))))))));
  }
  // END GENERATED zip

  // BEGIN GENERATED zip resources (generate.py, do not edit)
  /**
   * Acquires the given resources sequentially and combines their values using the finisher function.
   * <p>
   * Each resource is acquired after the previous one, and they are released in reverse order. If an
   * acquisition fails, the resources already acquired are released, the resources after it are not
   * acquired, and the resulting resource fails with that error. If the finisher throws an
   * exception, all of them are released, the last one first, and then the exception goes on.
   *
   * @param r0 a resource to combine
   * @param r1 a resource to combine
   * @param finisher the function used to combine the values
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, R> Resource<S, E, R> zip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Finisher2<T0, T1, R> finisher) {
    return r0.flatMap(_0 -> r1.map(_1 -> finisher.apply(_0, _1)));
  }

  /**
   * Acquires the given resources sequentially and combines their values using the finisher function.
   * <p>
   * Each resource is acquired after the previous one, and they are released in reverse order. If an
   * acquisition fails, the resources already acquired are released, the resources after it are not
   * acquired, and the resulting resource fails with that error. If the finisher throws an
   * exception, all of them are released, the last one first, and then the exception goes on.
   *
   * @param r0 a resource to combine
   * @param r1 a resource to combine
   * @param r2 a resource to combine
   * @param finisher the function used to combine the values
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T0> the type of the value of {@code r0}
   * @param <T1> the type of the value of {@code r1}
   * @param <T2> the type of the value of {@code r2}
   * @param <R> the type of the combined value
   * @return a new resource with the combined value
   */
  public static <S, E, T0, T1, T2, R> Resource<S, E, R> zip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Finisher3<T0, T1, T2, R> finisher) {
    return r0.flatMap(_0 -> r1.flatMap(_1 -> r2.map(_2 -> finisher.apply(_0, _1, _2))));
  }

  /**
   * Acquires the given resources sequentially and combines their values using the finisher function.
   * <p>
   * Each resource is acquired after the previous one, and they are released in reverse order. If an
   * acquisition fails, the resources already acquired are released, the resources after it are not
   * acquired, and the resulting resource fails with that error. If the finisher throws an
   * exception, all of them are released, the last one first, and then the exception goes on.
   *
   * @param r0 a resource to combine
   * @param r1 a resource to combine
   * @param r2 a resource to combine
   * @param r3 a resource to combine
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
  public static <S, E, T0, T1, T2, T3, R> Resource<S, E, R> zip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Finisher4<T0, T1, T2, T3, R> finisher) {
    return r0.flatMap(_0 ->
        r1.flatMap(_1 ->
        r2.flatMap(_2 ->
        r3.map(_3 -> finisher.apply(_0, _1, _2, _3)))));
  }

  /**
   * Acquires the given resources sequentially and combines their values using the finisher function.
   * <p>
   * Each resource is acquired after the previous one, and they are released in reverse order. If an
   * acquisition fails, the resources already acquired are released, the resources after it are not
   * acquired, and the resulting resource fails with that error. If the finisher throws an
   * exception, all of them are released, the last one first, and then the exception goes on.
   *
   * @param r0 a resource to combine
   * @param r1 a resource to combine
   * @param r2 a resource to combine
   * @param r3 a resource to combine
   * @param r4 a resource to combine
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
  public static <S, E, T0, T1, T2, T3, T4, R> Resource<S, E, R> zip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Finisher5<T0, T1, T2, T3, T4, R> finisher) {
    return r0.flatMap(_0 ->
        r1.flatMap(_1 ->
        r2.flatMap(_2 ->
        r3.flatMap(_3 ->
        r4.map(_4 -> finisher.apply(_0, _1, _2, _3, _4))))));
  }

  /**
   * Acquires the given resources sequentially and combines their values using the finisher function.
   * <p>
   * Each resource is acquired after the previous one, and they are released in reverse order. If an
   * acquisition fails, the resources already acquired are released, the resources after it are not
   * acquired, and the resulting resource fails with that error. If the finisher throws an
   * exception, all of them are released, the last one first, and then the exception goes on.
   *
   * @param r0 a resource to combine
   * @param r1 a resource to combine
   * @param r2 a resource to combine
   * @param r3 a resource to combine
   * @param r4 a resource to combine
   * @param r5 a resource to combine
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
  public static <S, E, T0, T1, T2, T3, T4, T5, R> Resource<S, E, R> zip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Resource<S, E, T5> r5,
      Finisher6<T0, T1, T2, T3, T4, T5, R> finisher) {
    return r0.flatMap(_0 ->
        r1.flatMap(_1 ->
        r2.flatMap(_2 ->
        r3.flatMap(_3 ->
        r4.flatMap(_4 ->
        r5.map(_5 -> finisher.apply(_0, _1, _2, _3, _4, _5)))))));
  }

  /**
   * Acquires the given resources sequentially and combines their values using the finisher function.
   * <p>
   * Each resource is acquired after the previous one, and they are released in reverse order. If an
   * acquisition fails, the resources already acquired are released, the resources after it are not
   * acquired, and the resulting resource fails with that error. If the finisher throws an
   * exception, all of them are released, the last one first, and then the exception goes on.
   *
   * @param r0 a resource to combine
   * @param r1 a resource to combine
   * @param r2 a resource to combine
   * @param r3 a resource to combine
   * @param r4 a resource to combine
   * @param r5 a resource to combine
   * @param r6 a resource to combine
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
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, R> Resource<S, E, R> zip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Resource<S, E, T5> r5,
      Resource<S, E, T6> r6,
      Finisher7<T0, T1, T2, T3, T4, T5, T6, R> finisher) {
    return r0.flatMap(_0 ->
        r1.flatMap(_1 ->
        r2.flatMap(_2 ->
        r3.flatMap(_3 ->
        r4.flatMap(_4 ->
        r5.flatMap(_5 ->
        r6.map(_6 -> finisher.apply(_0, _1, _2, _3, _4, _5, _6))))))));
  }

  /**
   * Acquires the given resources sequentially and combines their values using the finisher function.
   * <p>
   * Each resource is acquired after the previous one, and they are released in reverse order. If an
   * acquisition fails, the resources already acquired are released, the resources after it are not
   * acquired, and the resulting resource fails with that error. If the finisher throws an
   * exception, all of them are released, the last one first, and then the exception goes on.
   *
   * @param r0 a resource to combine
   * @param r1 a resource to combine
   * @param r2 a resource to combine
   * @param r3 a resource to combine
   * @param r4 a resource to combine
   * @param r5 a resource to combine
   * @param r6 a resource to combine
   * @param r7 a resource to combine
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
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, R> Resource<S, E, R> zip(
      Resource<S, E, T0> r0,
      Resource<S, E, T1> r1,
      Resource<S, E, T2> r2,
      Resource<S, E, T3> r3,
      Resource<S, E, T4> r4,
      Resource<S, E, T5> r5,
      Resource<S, E, T6> r6,
      Resource<S, E, T7> r7,
      Finisher8<T0, T1, T2, T3, T4, T5, T6, T7, R> finisher) {
    return r0.flatMap(_0 ->
        r1.flatMap(_1 ->
        r2.flatMap(_2 ->
        r3.flatMap(_3 ->
        r4.flatMap(_4 ->
        r5.flatMap(_5 ->
        r6.flatMap(_6 ->
        r7.map(_7 -> finisher.apply(_0, _1, _2, _3, _4, _5, _6, _7)))))))));
  }

  /**
   * Acquires the given resources sequentially and combines their values using the finisher function.
   * <p>
   * Each resource is acquired after the previous one, and they are released in reverse order. If an
   * acquisition fails, the resources already acquired are released, the resources after it are not
   * acquired, and the resulting resource fails with that error. If the finisher throws an
   * exception, all of them are released, the last one first, and then the exception goes on.
   *
   * @param r0 a resource to combine
   * @param r1 a resource to combine
   * @param r2 a resource to combine
   * @param r3 a resource to combine
   * @param r4 a resource to combine
   * @param r5 a resource to combine
   * @param r6 a resource to combine
   * @param r7 a resource to combine
   * @param r8 a resource to combine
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
  public static <S, E, T0, T1, T2, T3, T4, T5, T6, T7, T8, R> Resource<S, E, R> zip(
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
    return r0.flatMap(_0 ->
        r1.flatMap(_1 ->
        r2.flatMap(_2 ->
        r3.flatMap(_3 ->
        r4.flatMap(_4 ->
        r5.flatMap(_5 ->
        r6.flatMap(_6 ->
        r7.flatMap(_7 ->
        r8.map(_8 -> finisher.apply(_0, _1, _2, _3, _4, _5, _6, _7, _8))))))))));
  }
  // END GENERATED zip resources


  /**
   * Chains all the given programs sequentially ignoring all their results.
   *
   * @param programs the programs to be chained
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @return a new program representing the chained computation
   */
  @SafeVarargs
  public static <S, E> Program<S, E, Unit> chainAll(Program<S, E, ?>... programs) {
    Program<S, E, Unit> result = unit();
    for (int i = programs.length - 1; i >= 0; i--) {
      result = programs[i].andThen(result);
    }
    return result;
  }

  /**
   * Sequences a collection of programs into a single program containing a collection of success values.
   *
   * @param programs the programs to be sequenced
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a collection of programs sequenced
   */
  @SafeVarargs
  @SuppressWarnings("varargs")
  public static <S, E, T> Program<S, E, Collection<T>> sequence(Program<S, E, T>... programs) {
    return sequence(List.of(programs));
  }

  /**
   * Sequences a collection of programs into a single program containing a collection of success values.
   *
   * @param programs the programs to be sequenced
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a collection of programs sequenced
   */
  public static <S, E, T> Program<S, E, Collection<T>> sequence(Collection<Program<S, E, T>> programs) {
    return traverse(identity(), programs);
  }

  /**
   * Traverses a collection of values, applying the provided function to each value
   * and sequencing the results into a single program containing a collection of success values.
   *
   * <p>The function is called when the program is evaluated, with each value once the program of
   * the previous one has finished. If one fails, the function isn't called with the rest. An
   * exception thrown by the function is like one raised by its program.
   *
   * <p>The values are copied when the program is created, so later changes in the collection are
   * not seen.
   *
   * @param function the function used to map each value to a program
   * @param values the values to be traversed, not {@code null}
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the input values
   * @param <R> the type of the result
   * @return a new program representing the traversed computation with sequenced results
   */
  @SafeVarargs
  @SuppressWarnings("varargs")
  public static <S, E, T, R> Program<S, E, Collection<R>> traverse(
      Function<? super T, ? extends Program<S, E, R>> function, T... values) {
    return traverse(function, List.of(values));
  }

  /**
   * Traverses a collection of values, applying the provided function to each value
   * and sequencing the results into a single program containing a collection of success values.
   *
   * <p>The function is called when the program is evaluated, with each value once the program of
   * the previous one has finished. If one fails, the function isn't called with the rest. An
   * exception thrown by the function is like one raised by its program.
   *
   * <p>The values are copied when the program is created, so later changes in the collection are
   * not seen.
   *
   * @param function the function used to map each value to a program
   * @param values the values to be traversed, not {@code null}
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the input values
   * @param <R> the type of the result
   * @return a new program representing the traversed computation with sequenced results
   */
  public static <S, E, T, R> Program<S, E, Collection<R>> traverse(
      Function<? super T, ? extends Program<S, E, R>> function, Collection<T> values) {
    requireNonNull(function);
    var inputs = List.copyOf(values);
    return suspend(() -> traverseFrom(function, inputs, 0, TreePVector.empty()));
  }

  /**
   * Catches all errors during the execution of the program and recovers using the provided function.
   *
   * @param program the program to be executed
   * @param recover the function used to recover from errors
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <F> the type of the new error
   * @param <T> the type of the result
   * @return a new program representing the computation with error handling
   */
  public static <S, E, F, T> Program<S, F, T> recover(Program<S, E, T> program,
      Function<? super E, ? extends Program<S, F, T>> recover) {
    return program.flatMapError(recover);
  }

  /**
   * Creates a new program that represents a computation that attempts to execute the given supplier and maps any
   * exceptions to errors using the provided function.
   *
   * @param supplier the supplier of the value
   * @param mapError the function used to map exceptions to errors
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing a computation that attempts to execute the supplier and maps exceptions to errors
   */
  public static <S, E, T> Program<S, E, T> attempt(
      CheckedSupplier<? extends T> supplier, Function<? super Throwable, ? extends E> mapError) {
    return Program.<S, T>attempt(supplier).mapError(mapError);
  }

  /**
   * Catches all errors during the execution of the program and recovers using the provided function.
   *
   * @param program the program to be executed
   * @param recover the function used to recover from errors
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the computation with error handling
   */
  public static <S, E, T> Program<S, E, T> catchAll(Program<S, E, T> program,
      Function<? super Throwable, ? extends Program<S, E, T>> recover) {
    return program.catchAll(recover);
  }

  /**
   * Runs a program with an environment derived from the environment of the program that runs it, see
   * {@link Program#local(Function)}.
   *
   * @param program the program to run with the new environment
   * @param mapper the function that creates the environment of the program from the current one
   * @param <S> the type of the environment of the program
   * @param <R> the type of the environment of the program that runs it
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a program that runs the program with the environment created by the mapper
   */
  public static <S, R, E, T> Program<R, E, T> local(Program<S, E, T> program,
      Function<? super R, ? extends S> mapper) {
    return program.local(mapper);
  }

  /**
   * Runs a program with the given environment, see {@link Program#provide(Object)}.
   *
   * @param program the program to run with the given environment
   * @param state the environment of the program
   * @param <S> the type of the environment of the program
   * @param <R> the type of the environment of the program that runs it
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a program that runs the program with the given environment
   */
  public static <S, R, E, T> Program<R, E, T> provide(Program<S, E, T> program, S state) {
    return program.provide(state);
  }

  /**
   * Installs a finalizer in a program.
   *
   * @param program the program to install the finalizer
   * @param finalizer the finalizer to install in the program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return the same program but with the finalizer
   */
  public static <S, E, T> Program<S, E, T> ensuring(Program<S, E, T> program, Program<S, Void, ?> finalizer) {
    return program.ensuring(finalizer);
  }

  /**
   * Installs an on-cancel finalizer in a program.
   *
   * @param program the program to install the finalizer
   * @param finalizer the on-cancel finalizer to install in the program
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return the same program but with the on-cancel finalizer
   */
  public static <S, E, T> Program<S, E, T> onCancel(Program<S, E, T> program, Program<S, Void, ?> finalizer) {
    return program.onCancel(finalizer);
  }

  /**
   * Installs an on-exit finalizer in a program.
   *
   * @param program the program to install the finalizer
   * @param finalizer the function that produces the finalizer program for the outcome
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return the same program but with the on-exit finalizer
   */
  public static <S, E, T> Program<S, E, T> onExit(Program<S, E, T> program,
      Function<? super Outcome<E, T>, ? extends Program<S, Void, ?>> finalizer) {
    return program.onExit(finalizer);
  }

  /**
   * Delays the execution of the program using the provided delay and supplier.
   *
   * @param delay the time to wait
   * @param supplier the supplier of the value to be returned after the delay
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the delayed computation
   */
  public static <S, E, T> Program<S, E, T> delayed(Delay delay, Supplier<T> supplier) {
    return delayed(delay, Program.supply(supplier));
  }

  /**
   * Delays the execution of the program using the provided delay.
   *
   * @param delay the time to wait
   * @param program the next program to be executed after the delay
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a new program representing the delayed computation
   */
  public static <S, E, T> Program<S, E, T> delayed(Delay delay, Program<S, E, T> program) {
    return pipe(
        Program.sleep(delay),
        _ -> program
        );
  }

  /**
   * Creates a function that branches the program based on a condition.
   *
   * @param condition the condition used to branch the program
   * @param onTrue the function to be executed if the condition is true
   * @param otherwise the function to be executed if the condition is false
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the input value
   * @param <R> the type of the result
   * @return a function that branches the program based on a condition
   */
  public static <S, E, T, R> Function<T, Program<S, E, R>> branch(
      Predicate<? super T> condition,
      Function<? super T, ? extends Program<S, E, R>> onTrue,
      Function<? super T, ? extends Program<S, E, R>> otherwise) {
    return value -> {
      if (condition.test(value)) {
        return onTrue.apply(value);
      }
      return otherwise.apply(value);
    };
  }

  /**
   * Creates a function that branches the program based on a boolean condition.
   *
   * @param onTrue the program to be executed if the condition is true
   * @param otherwise the program to be executed if the condition is false
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the result
   * @return a function that branches the program based on a boolean condition
   */
  public static <S, E, T> Function<Boolean, Program<S, E, T>> branch(
      Supplier<? extends Program<S, E, T>> onTrue, Supplier<? extends Program<S, E, T>> otherwise) {
    return branch(r -> r, _ -> onTrue.get(), _ -> otherwise.get());
  }

  /**
   * Runs the given program only if the condition is true, and discards its result.
   *
   * <p>The condition is checked when this method is called, not when the program runs: inside a
   * {@link Program#flatMap(Function)} both happen at the same time, but a program built once and run
   * many times keeps the first value. For a condition that can change between runs, use
   * {@link #when(Program, Program)}.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param condition whether to run the program
   * @param program the program to run when the condition is true
   * @return a program that runs the given program, or does nothing
   */
  public static <S, E> Program<S, E, Unit> when(boolean condition, Program<S, E, ?> program) {
    if (condition) {
      return program.discard();
    }
    return unit();
  }

  /**
   * Runs the given program only if the condition is false, and discards its result. The
   * condition is checked when this method is called, see {@link #when(boolean, Program)}.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param condition whether to skip the program
   * @param program the program to run when the condition is false
   * @return a program that runs the given program, or does nothing
   */
  public static <S, E> Program<S, E, Unit> unless(boolean condition, Program<S, E, ?> program) {
    return when(!condition, program);
  }

  /**
   * Runs the condition, and then the given program only if the condition yields true. The result
   * of the program is discarded, and an error of the condition is propagated.
   *
   * <p>The condition is checked each time the program runs: for example, with a {@link Ref},
   * {@code when(enabled.get(), program)} runs the program only while the reference holds true.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param condition the program that decides whether to run the program
   * @param program the program to run when the condition yields true
   * @return a program that runs the given program, or does nothing
   */
  public static <S, E> Program<S, E, Unit> when(Program<S, E, Boolean> condition, Program<S, E, ?> program) {
    return condition.flatMap(value -> when(value, program));
  }

  /**
   * Runs the condition, and then the given program only if the condition yields false. The
   * result of the program is discarded, and an error of the condition is propagated.
   *
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param condition the program that decides whether to skip the program
   * @param program the program to run when the condition yields false
   * @return a program that runs the given program, or does nothing
   */
  public static <S, E> Program<S, E, Unit> unless(Program<S, E, Boolean> condition, Program<S, E, ?> program) {
    return condition.flatMap(value -> unless(value, program));
  }

  /**
   * Creates a new program that represents a computation that acquires a resource, uses it, and then releases it.
   *
   * @param acquire the supplier of the resource to be acquired
   * @param use the function used to use the acquired resource
   * @param <S> the type of the state
   * @param <T> the type of the resource
   * @param <R> the type of the result
   * @return a new program representing a computation that acquires a resource, uses it, and then releases it
   */
  public static <S, T extends AutoCloseable, R> Program<S, Throwable, R> bracket(
      CheckedSupplier<? extends T> acquire, Function<? super T, ? extends Program<S, Throwable, R>> use) {
    return bracket(
        Program.attempt(acquire),
        use,
        Combine::close);
  }

  /**
   * Creates a new program that represents a computation that acquires a resource, uses it, and then releases it
   *
   * <p>Acquiring and releasing the resource can't be cancelled, and once acquired the resource is
   * released whether {@code use} succeeds, fails, throws an exception or is cancelled.
   *
   * @param acquire the supplier of the resource to be acquired
   * @param use the function used to use the acquired resource
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the resource
   * @param <R> the type of the result
   * @return a new program representing a computation that acquires a resource, uses it, and then releases it
   */
  public static <S, E, T extends AutoCloseable, R> Program<S, E, R> bracket(
      Program<S, E, T> acquire,
      Function<? super T, ? extends Program<S, E, R>> use) {
    return bracket(acquire, use, Combine::close);
  }

  /**
   * Creates a new program that represents a computation that acquires a resource, uses it, and then releases it
   *
   * <p>Acquiring and releasing the resource can't be cancelled, and once acquired the resource is
   * released whether {@code use} succeeds, fails, throws an exception or is cancelled.
   *
   * @param acquire the supplier of the resource to be acquired
   * @param use the function used to use the acquired resource
   * @param release the function used to release the acquired resource. It can't fail with an
   *     error, only throw an exception, which replaces the result of {@code use}, or is added as
   *     suppressed to the exception thrown by {@code use}
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the resource
   * @param <R> the type of the result
   * @return a new program representing a computation that acquires a resource, uses it, and then releases it
   */
  public static <S, E, T, R> Program<S, E, R> bracket(
      Program<S, E, T> acquire,
      Function<? super T, ? extends Program<S, E, R>> use,
      Function<? super T, ? extends Program<S, Void, ?>> release) {
    return bracketFull(_ -> acquire, use, release);
  }

  /**
   * Creates a new program that acquires a resource, uses it, and then releases it, where the
   * acquisition can make some of its steps cancelable.
   *
   * <p>Like {@link #bracket(Program, Function, Function)}, the acquisition runs in an uncancelable
   * region, so once the resource is acquired there is no window where it could be lost before its
   * release is guaranteed. The acquire function receives a {@link Poll}: only the programs wrapped
   * with it can be cancelled, like waiting for a connection from an exhausted pool. Wrap only the
   * steps that wait, never the one that actually obtains the resource: if a cancellation arrives
   * inside a polled program, the resource isn't acquired yet, so it isn't released either. So don't
   * write {@code poll.apply(pool.open())}: a connection opened just when the cancellation arrives
   * would be lost without being released.
   *
   * <p>Once acquired, the resource is released whether {@code use} succeeds, fails, throws an
   * exception or is cancelled.
   *
   * @param acquire the function that receives the {@link Poll} and returns the acquisition
   * @param use the function used to use the acquired resource
   * @param release the function used to release the acquired resource. It can't fail with an
   *     error, only throw an exception, which replaces the result of {@code use}, or is added as
   *     suppressed to the exception thrown by {@code use}
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the resource
   * @param <R> the type of the result
   * @return a new program representing a computation that acquires a resource, uses it, and then releases it
   */
  public static <S, E, T, R> Program<S, E, R> bracketFull(
      Function<? super Poll, ? extends Program<S, E, T>> acquire,
      Function<? super T, ? extends Program<S, E, R>> use,
      Function<? super T, ? extends Program<S, Void, ?>> release) {
    requireNonNull(release);
    return bracketCaseFull(acquire, use, (resource, _) -> release.apply(resource));
  }

  /**
   * Creates a new program that acquires a resource, uses it, and then releases it, where the
   * release receives how the use ended.
   *
   * <p>Like {@link #bracket(Program, Function, Function)}, but the release also receives the
   * {@link Outcome} of {@code use}, so it can act differently depending on how it ended, like
   * committing a transaction when it succeeded and rolling it back otherwise:
   * <ul>
   *   <li>{@link Outcome.Succeeded} with the value, if {@code use} succeeded.</li>
   *   <li>{@link Outcome.Failed} with the error, if it failed with an error.</li>
   *   <li>{@link Outcome.Errored} with the exception, if it threw one.</li>
   *   <li>{@link Outcome.Canceled}, if it was cancelled.</li>
   * </ul>
   *
   * <p>If the acquisition fails, nothing is acquired and the release doesn't run.
   *
   * @param acquire the program that acquires the resource
   * @param use the function used to use the acquired resource
   * @param release the function used to release the acquired resource, with the outcome of
   *     {@code use}. It can't fail with an error, only throw an exception, which replaces the result
   *     of {@code use}, or is added as suppressed to the exception thrown by {@code use}
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the resource
   * @param <R> the type of the result
   * @return a new program representing a computation that acquires a resource, uses it, and then releases it
   */
  public static <S, E, T, R> Program<S, E, R> bracketCase(
      Program<S, E, T> acquire,
      Function<? super T, ? extends Program<S, E, R>> use,
      BiFunction<? super T, ? super Outcome<E, R>, ? extends Program<S, Void, ?>> release) {
    requireNonNull(acquire);
    return bracketCaseFull(_ -> acquire, use, release);
  }

  /**
   * Creates a new program that acquires a resource, uses it, and then releases it, where the
   * acquisition can make some of its steps cancelable and the release receives how the use ended.
   *
   * <p>It combines {@link #bracketFull(Function, Function, Function)}, for the {@link Poll} of the
   * acquisition, and {@link #bracketCase(Program, Function, BiFunction)}, for the {@link Outcome}
   * that the release receives.
   *
   * <p>The acquisition follows the same rules as {@code bracketFull}: it runs in an uncancelable
   * region, and only the programs wrapped with the {@link Poll} can be cancelled, like waiting for
   * a connection. If a cancellation arrives there, nothing is acquired and the release doesn't run.
   *
   * @param acquire the function that receives the {@link Poll} and returns the acquisition
   * @param use the function used to use the acquired resource
   * @param release the function used to release the acquired resource, with the outcome of
   *     {@code use}. It can't fail with an error, only throw an exception, which replaces the result
   *     of {@code use}, or is added as suppressed to the exception thrown by {@code use}
   * @param <S> the type of the state
   * @param <E> the type of the error
   * @param <T> the type of the resource
   * @param <R> the type of the result
   * @return a new program representing a computation that acquires a resource, uses it, and then releases it
   */
  public static <S, E, T, R> Program<S, E, R> bracketCaseFull(
      Function<? super Poll, ? extends Program<S, E, T>> acquire,
      Function<? super T, ? extends Program<S, E, R>> use,
      BiFunction<? super T, ? super Outcome<E, R>, ? extends Program<S, Void, ?>> release) {
    requireNonNull(acquire);
    requireNonNull(use);
    requireNonNull(release);
    // the acquisition runs in the closed part of the region, except what it wraps with the poll.
    // Installing the finalizer never observes a cancellation, so there is no gap between acquiring
    // the resource and guaranteeing its release: a cancellation requested meanwhile takes effect
    // when the polled use starts, and the release runs with Canceled
    return uncancelable(poll -> pipe(
        suspend(() -> acquire.apply(poll)),
        // use is called inside suspend, after the finalizer is installed, and the release when the
        // use ends: if they throw while building their programs, it's like the program throwing
        resource -> poll.apply(suspend(() -> use.apply(resource)))
            .onExit(outcome -> release.apply(resource, outcome))
        ));
  }

  // the recursion is the last step of each program, so it doesn't grow the stack. The results are
  // immutable and passed along, so the program can be evaluated more than once
  private static <S, E, T, R> Program<S, E, Collection<R>> traverseFrom(
      Function<? super T, ? extends Program<S, E, R>> function, List<T> inputs, int index, PVector<R> results) {
    if (index == inputs.size()) {
      return success(results);
    }
    return pipe(
        function.apply(inputs.get(index)),
        result -> traverseFrom(function, inputs, index + 1, results.plus(result)));
  }

  static <S, E, T extends AutoCloseable> Program<S, E, Unit> close(T resource) {
    return Program.task(() -> {
      try {
        resource.close();
      } catch (Exception e) {
        Fatal.sneakyThrow(e);
      }
    });
  }
}
