/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.laws;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.github.tonivade.purefun.Kind;
import com.github.tonivade.purefun.core.Function1;
import com.github.tonivade.purefun.typeclasses.Functor;

import java.util.function.Function;

public class FunctorLaws<F extends Kind<F, ?>> {

  private final Function<Kind<F, ?>, Object> eval;

  public FunctorLaws(Function<Kind<F, ?>, Object> eval) {
    this.eval = eval;
  }

  public void verifyLaws(Functor<F> functor, Kind<F, String> value) {
    assertAll(() -> identity(functor, value),
              () -> composition(functor, value, String::toUpperCase, String::length));
  }

  private <A> void identity(Functor<F> functor, Kind<F, A> value) {
    assertEquals(eval.apply(value), eval.apply(functor.map(value, Function1.identity())), "identity law");
  }

  private <A, B, C> void composition(
      Functor<F> functor, Kind<F, A> value, Function1<A, B> f, Function1<B, C> g) {
    assertEquals(eval.apply(functor.map(functor.map(value, f), g)),
                 eval.apply(functor.map(value, f.andThen(g))),
                 "composition law");
  }
}
