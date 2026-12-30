/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.instances;

import com.github.tonivade.diesel.Program;
import com.github.tonivade.diesel.laws.ApplicativeLaws;
import com.github.tonivade.diesel.laws.FunctorLaws;
import com.github.tonivade.diesel.laws.MonadLaws;
import com.github.tonivade.diesel.laws.SelectiveLaws;
import com.github.tonivade.purefun.Kind;

import org.junit.jupiter.api.Test;

class ProgramInstancesTest {

  final FunctorLaws<Program<Void, Void, ?>> functorLaws = new FunctorLaws<>(ProgramInstancesTest::eval);
  final ApplicativeLaws<Program<Void, Void, ?>> applicativeLaws = new ApplicativeLaws<>(ProgramInstancesTest::eval);
  final SelectiveLaws<Program<Void, Void, ?>> selectiveLaws = new SelectiveLaws<>(ProgramInstancesTest::eval);
  final MonadLaws<Program<Void, Void, ?>> monadLaws = new MonadLaws<>(ProgramInstancesTest::eval);

  @Test
  void shouldVerifyFunctorLaws() {
    functorLaws.verifyLaws(ProgramInstances.functor(), Program.success("hola mundo"));
  }

  @Test
  void shouldVerifyApplicativeLaws() {
    applicativeLaws.verifyLaws(ProgramInstances.applicative());
  }

  @Test
  void shouldVerifySelectiveLaws() {
    selectiveLaws.verifyLaws(ProgramInstances.selective());
  }

  @Test
  void shouldVerifyMonadLaws() {
    monadLaws.verifyLaws(ProgramInstances.monad());
  }

  private static Object eval(Kind<Program<Void, Void, ?>, ?> p) {
    return Program.toProgram(p).evalOrElseThrow();
  }
}
