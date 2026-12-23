/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Combine.unless;
import static com.github.tonivade.diesel.Combine.when;
import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.success;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class WhenUnlessTest {

  @Test
  void whenRunsTheProgramIfTheConditionIsTrue() {
    var counter = new AtomicInteger();

    Program<Void, Void, Unit> program = when(true, increment(counter));

    assertThat(program.eval()).isEqualTo(Result.success(Unit.unit()));
    assertThat(counter).hasValue(1);
  }

  @Test
  void whenSkipsTheProgramIfTheConditionIsFalse() {
    var counter = new AtomicInteger();

    Program<Void, Void, Unit> program = when(false, increment(counter));

    assertThat(program.eval()).isEqualTo(Result.success(Unit.unit()));
    assertThat(counter).hasValue(0);
  }

  @Test
  void unlessRunsTheProgramIfTheConditionIsFalse() {
    var counter = new AtomicInteger();

    Program<Void, Void, Unit> program = unless(false, increment(counter));

    assertThat(program.eval()).isEqualTo(Result.success(Unit.unit()));
    assertThat(counter).hasValue(1);
  }

  @Test
  void unlessSkipsTheProgramIfTheConditionIsTrue() {
    var counter = new AtomicInteger();

    Program<Void, Void, Unit> program = unless(true, increment(counter));

    assertThat(program.eval()).isEqualTo(Result.success(Unit.unit()));
    assertThat(counter).hasValue(0);
  }

  @Test
  void whenPropagatesTheErrorOfTheProgram() {
    Program<Void, String, Unit> program = when(true, failure("error"));

    assertThat(program.eval()).isEqualTo(Result.failure("error"));
  }

  @Test
  void whenWithAProgramChecksTheConditionEachTimeItRuns() {
    var counter = new AtomicInteger();
    var ref = Ref.of(true);

    Program<Void, Void, Unit> program = when(ref.get(), increment(counter));

    program.eval();
    assertThat(counter).hasValue(1);

    ref.<Void, Void>set(false).eval();
    program.eval();
    assertThat(counter).hasValue(1);
  }

  @Test
  void unlessWithAProgramChecksTheConditionEachTimeItRuns() {
    var counter = new AtomicInteger();
    var ref = Ref.of(true);

    Program<Void, Void, Unit> program = unless(ref.get(), increment(counter));

    program.eval();
    assertThat(counter).hasValue(0);

    ref.<Void, Void>set(false).eval();
    program.eval();
    assertThat(counter).hasValue(1);
  }

  @Test
  void whenWithAProgramPropagatesTheErrorOfTheProgram() {
    Program<Void, String, Unit> program = when(success(true), failure("error"));

    assertThat(program.eval()).isEqualTo(Result.failure("error"));
  }

  @Test
  void whenWithAProgramPropagatesTheErrorOfTheCondition() {
    var counter = new AtomicInteger();

    Program<Void, String, Unit> program = when(Program.<Void, String, Boolean>failure("error"), increment(counter));

    assertThat(program.eval()).isEqualTo(Result.failure("error"));
    assertThat(counter).hasValue(0);
  }

  @Test
  void unlessWithAProgramPropagatesTheErrorOfTheCondition() {
    var counter = new AtomicInteger();

    Program<Void, String, Unit> program = unless(Program.<Void, String, Boolean>failure("error"), increment(counter));

    assertThat(program.eval()).isEqualTo(Result.failure("error"));
    assertThat(counter).hasValue(0);
  }

  @Test
  void whenInsideAFlatMap() {
    var counter = new AtomicInteger();

    Program<Void, Void, Integer> program = Program.<Void, Void, Integer>success(11)
        .flatMap(value -> pipe(when(value > 10, increment(counter)), _ -> success(value)));

    assertThat(program.eval()).isEqualTo(Result.success(11));
    assertThat(counter).hasValue(1);
  }

  @Test
  void whenWithASuccessCondition() {
    var counter = new AtomicInteger();

    Program<Void, Void, Unit> program = when(success(true), increment(counter));

    program.eval();

    assertThat(counter).hasValue(1);
  }

  private static <S, E> Program<S, E, Integer> increment(AtomicInteger counter) {
    return Program.supply(counter::incrementAndGet);
  }
}
