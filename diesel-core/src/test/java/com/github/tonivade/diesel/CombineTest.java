/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.chain;
import static com.github.tonivade.diesel.Combine.chainAll;
import static com.github.tonivade.diesel.Combine.delayed;
import static com.github.tonivade.diesel.Combine.sequence;
import static com.github.tonivade.diesel.Combine.traverse;
import static com.github.tonivade.diesel.Combine.zip;
import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.supply;
import static com.github.tonivade.diesel.Program.task;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.tonivade.diesel.ProgramTest.Tuple;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoSettings;

@MockitoSettings
class CombineTest {

  private final TestClock clock = new TestClock();

  @Test
  void shouldSerialize() throws Exception {
    var p1 = delayed(Delay.ofSeconds(2), () -> 10);
    var p2 = delayed(Delay.ofSeconds(2), () -> "hello");

    var future = clock.eval(zip(p1, p2, Tuple::new).timed());
    clock.awaitTimers(1);
    clock.advance(Delay.ofSeconds(2));
    clock.awaitTimers(1);
    clock.advance(Delay.ofSeconds(2));
    var result = future.get().getOrElseThrow();

    assertThat(result.duration())
      .isEqualTo(Duration.ofSeconds(4));
    assertThat(result.value())
      .isEqualTo(new Tuple<>(10, "hello"));
  }

  @Test
  void shouldExecuteAllPrograms(@Mock Supplier<String> supplier) {
    when(supplier.get()).thenReturn("hi!");

    chainAll(supply(supplier), supply(supplier), supply(supplier)).evalOrElseThrow();

    verify(supplier, times(3)).get();
  }

  @Test
  void shouldExecuteAllProgramsAndCollectsResult(@Mock Supplier<String> supplier) {
    when(supplier.get()).thenReturn("1", "2", "3");

    var result = sequence(supply(supplier), supply(supplier), supply(supplier)).evalOrElseThrow();

    assertThat(result).isEqualTo(List.of("1", "2", "3"));
    verify(supplier, times(3)).get();
  }

  @Test
  void traverseCallsTheFunctionOnlyWhenEvaluated() {
    var events = new ArrayList<String>();
    Program<Void, Void, Collection<Integer>> program = traverse(i -> {
      events.add("call " + i);
      return chain(task(() -> events.add("run " + i)), _ -> i * 10);
    }, List.of(1, 2));

    assertThat(events).isEmpty();
    assertThat(program.evalOrElseThrow()).containsExactly(10, 20);
    assertThat(program.evalOrElseThrow()).containsExactly(10, 20);
    assertThat(events).containsExactly(
        "call 1", "run 1", "call 2", "run 2",
        "call 1", "run 1", "call 2", "run 2");
  }

  @Test
  void traverseDoesNotCallTheFunctionAfterAFailure() {
    var called = new ArrayList<Integer>();
    Program<Void, String, Collection<Integer>> program = traverse(i -> {
      called.add(i);
      return i == 2 ? failure("error") : success(i);
    }, List.of(1, 2, 3));

    assertThat(program.eval()).isEqualTo(Result.failure("error"));
    assertThat(called).containsExactly(1, 2);
  }

  @Test
  void traverseRaisesTheExceptionOfTheFunctionWhenEvaluated() {
    Program<Void, Void, Collection<Integer>> program = traverse(_ -> {
      throw new UnsupportedOperationException();
    }, List.of(1));

    assertThat(program.catchAll(_ -> success(List.of(-1))).evalOrElseThrow()).containsExactly(-1);
  }

  @Test
  void traverseCopiesTheValues() {
    var values = new ArrayList<>(List.of(1, 2));
    Program<Void, Void, Collection<Integer>> program = traverse(Program::success, values);

    values.add(3);

    assertThat(program.evalOrElseThrow()).containsExactly(1, 2);
  }

  @Test
  void traverseIsStackSafe() {
    var values = IntStream.range(0, 100_000).boxed().toList();
    Program<Void, Void, Collection<Integer>> program = traverse(Program::success, values);

    assertThat(program.evalOrElseThrow()).hasSize(100_000);
  }

  @Test
  void shouldSequenceWhenEvaluatedTwice() {
    var program = sequence(success(1), success(2));

    var first = program.evalOrElseThrow();
    var second = program.evalOrElseThrow();

    assertThat(first).containsExactly(1, 2);
    assertThat(second).containsExactly(1, 2);
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldChainAllWithoutStackOverflow() {
    Program<Void, Void, Integer>[] programs = new Program[100_000];
    Arrays.fill(programs, success(1));

    var result = chainAll(programs).evalOrElseThrow();

    assertThat(result).isEqualTo(Unit.unit());
  }
}
