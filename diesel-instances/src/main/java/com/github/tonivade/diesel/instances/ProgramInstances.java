/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.instances;

import com.github.tonivade.diesel.Program;
import com.github.tonivade.purefun.typeclasses.Applicative;
import com.github.tonivade.purefun.typeclasses.ApplicativeError;
import com.github.tonivade.purefun.typeclasses.Functor;
import com.github.tonivade.purefun.typeclasses.Monad;
import com.github.tonivade.purefun.typeclasses.MonadError;
import com.github.tonivade.purefun.typeclasses.MonadThrow;
import com.github.tonivade.purefun.typeclasses.Selective;

public class ProgramInstances {

  @SuppressWarnings("unchecked")
  public static <S, E> Functor<Program<S, E, ?>> functor() {
    return (ProgramFunctor<S, E>) ProgramFunctor.INSTANCE;
  }

  @SuppressWarnings("unchecked")
  public static <S, E> Applicative<Program<S, E, ?>> applicative() {
    return (ProgramApplicative<S, E>) ProgramApplicative.INSTANCE;
  }

  @SuppressWarnings("unchecked")
  public static <S, E> ApplicativeError<Program<S, E, ?>, E> applicativeError() {
    return (ProgramMonadError<S, E>) ProgramMonadError.INSTANCE;
  }

  @SuppressWarnings("unchecked")
  public static <S, E> Selective<Program<S, E, ?>> selective() {
    return (ProgramMonad<S, E>) ProgramMonad.INSTANCE;
  }

  @SuppressWarnings("unchecked")
  public static <S, E> Monad<Program<S, E, ?>> monad() {
    return (ProgramMonad<S, E>) ProgramMonad.INSTANCE;
  }

  @SuppressWarnings("unchecked")
  public static <S, E> MonadError<Program<S, E, ?>, E> monadError() {
    return (ProgramMonadError<S, E>) ProgramMonadError.INSTANCE;
  }

  @SuppressWarnings("unchecked")
  public static <S> MonadThrow<Program<S, Throwable, ?>> monadThrow() {
    return (ProgramMonadThrow<S>) ProgramMonadThrow.INSTANCE;
  }
}
