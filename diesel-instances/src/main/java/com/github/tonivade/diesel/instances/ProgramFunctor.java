/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.instances;

import com.github.tonivade.diesel.Program;
import com.github.tonivade.purefun.Kind;
import com.github.tonivade.purefun.core.Function1;
import com.github.tonivade.purefun.typeclasses.Functor;

class ProgramFunctor<S, E> implements Functor<Program<S, E, ?>> {

  static final ProgramFunctor<?, ?> INSTANCE = new ProgramFunctor<>();

  @Override
  public <T, R> Program<S, E, R> map(Kind<Program<S, E, ?>, ? extends T> value,
      Function1<? super T, ? extends R> map) {
    return value.fix(Program::toProgram).map(map::apply);
  }
}
