/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.instances;

import com.github.tonivade.diesel.Program;
import com.github.tonivade.purefun.Kind;
import com.github.tonivade.purefun.core.Function1;
import com.github.tonivade.purefun.typeclasses.Monad;

class ProgramMonad<S, E> implements Monad<Program<S, E, ?>> {

  static final ProgramMonad<?, ?> INSTANCE = new ProgramMonad<>();

  @Override
  public <T> Program<S, E, T> pure(T value) {
    return Program.success(value);
  }

  @Override
  public <T, R> Program<S, E, R> flatMap(Kind<Program<S, E, ?>, ? extends T> value,
      Function1<? super T, ? extends Kind<Program<S, E, ?>, ? extends R>> map) {
    return value.fix(Program::toProgram)
        .flatMap(map.andThen(Program::toProgram));
  }
}
