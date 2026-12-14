/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.instances;

import com.github.tonivade.diesel.Program;
import com.github.tonivade.purefun.Kind;
import com.github.tonivade.purefun.core.Function1;
import com.github.tonivade.purefun.typeclasses.Applicative;

class ProgramApplicative<S, E> extends ProgramFunctor<S, E> implements Applicative<Program<S, E, ?>> {

  static final ProgramApplicative<?, ?> INSTANCE = new ProgramApplicative<>();

  @Override
  public <T> Program<S, E, T> pure(T value) {
    return Program.success(value);
  }

  @Override
  public <T, R> Program<S, E, R> ap(Kind<Program<S, E, ?>, ? extends T> value,
      Kind<Program<S, E, ?>, ? extends Function1<? super T, ? extends R>> apply) {
    return Program.toProgram(value)
        .flatMap(t -> Program.toProgram(apply).map(f -> f.apply(t)));
  }
}
