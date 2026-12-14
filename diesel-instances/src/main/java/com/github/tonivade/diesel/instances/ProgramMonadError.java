/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.instances;

import com.github.tonivade.diesel.Program;
import com.github.tonivade.purefun.Kind;
import com.github.tonivade.purefun.core.Function1;
import com.github.tonivade.purefun.typeclasses.MonadError;

class ProgramMonadError<S, E> extends ProgramMonad<S, E> implements MonadError<Program<S, E, ?>, E> {

  static final ProgramMonadError<?, ?> INSTANCE = new ProgramMonadError<>();

  @Override
  public <A> Program<S, E, A> raiseError(E error) {
    return Program.failure(error);
  }

  @Override
  public <A> Kind<Program<S, E, ?>, A> handleErrorWith(Kind<Program<S, E, ?>, A> value,
      Function1<? super E, ? extends Kind<Program<S, E, ?>, ? extends A>> handler) {
    return Program.toProgram(value)
        .flatMapError(error -> handler.andThen(Program::toProgram).apply(error));
  }
}
