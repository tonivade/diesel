/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.instances;

import com.github.tonivade.diesel.Program;
import com.github.tonivade.purefun.typeclasses.MonadThrow;

class ProgramMonadThrow<S> extends ProgramMonadError<S, Throwable> implements MonadThrow<Program<S, Throwable, ?>> {

  static final ProgramMonadThrow<?> INSTANCE = new ProgramMonadThrow<>();

}
