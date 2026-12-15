package com.github.tonivade.diesel.instances;

import com.github.tonivade.diesel.Program;
import com.github.tonivade.diesel.laws.ApplicativeLaws;
import com.github.tonivade.diesel.laws.FunctorLaws;
import com.github.tonivade.diesel.laws.MonadLaws;
import com.github.tonivade.diesel.laws.SelectiveLaws;

import org.junit.jupiter.api.Test;

class ProgramInstancesTest {

  final FunctorLaws<Program<Void, Void, ?>> functorLaws = new FunctorLaws<>(p -> Program.toProgram(p).evalOrElseThrow());
  final ApplicativeLaws<Program<Void, Void, ?>> applicativeLaws = new ApplicativeLaws<>(p -> Program.toProgram(p).evalOrElseThrow());
  final SelectiveLaws<Program<Void, Void, ?>> selectiveLaws = new SelectiveLaws<>(p -> Program.toProgram(p).evalOrElseThrow());
  final MonadLaws<Program<Void, Void, ?>> monadLaws = new MonadLaws<>(p -> Program.toProgram(p).evalOrElseThrow());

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
}
