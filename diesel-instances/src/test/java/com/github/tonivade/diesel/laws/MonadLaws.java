/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.laws;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.github.tonivade.purefun.Kind;
import com.github.tonivade.purefun.core.Function1;
import com.github.tonivade.purefun.typeclasses.Monad;

import java.util.function.Function;

public class MonadLaws<F extends Kind<F, ?>> {

  private final Function<Kind<F, ?>, Object> eval;

  public MonadLaws(Function<Kind<F, ?>, Object> eval) {
    this.eval = eval;
  }

  public void verifyLaws(Monad<F> monad) {
    assertAll(() -> leftIdentity(monad, monad.pure("hola mundo!"), String::toUpperCase),
              () -> rightIdentity(monad, monad.pure("hola mundo!")),
              () -> associativity(monad, monad.pure("hola mundo!"), String::toLowerCase, String::length));
  }

  private <A, B> void leftIdentity(Monad<F> monad, Kind<F, A> value, Function1<A, B> f) {
    assertEquals(eval.apply(monad.map(value, f)),
                 eval.apply(monad.flatMap(value, a -> monad.pure(f.apply(a)))),
                 "left identity law");
  }

  private <A> void rightIdentity(Monad<F> monad, Kind<F, A> value) {
    assertEquals(eval.apply(value),
                 eval.apply(monad.flatMap(value, monad::<A>pure)),
                 "right identity law");
  }

  private <A, B, C> void associativity(
      Monad<F> monad, Kind<F, A> value, Function1<A, B> f, Function1<B, C> g) {
    assertEquals(eval.apply(monad.flatMap(monad.flatMap(value, v1 -> monad.pure(f.apply(v1))), v2 -> monad.pure(g.apply(v2)))),
                 eval.apply(monad.flatMap(value, v1 -> monad.flatMap(monad.pure(f.apply(v1)), v2 -> monad.pure(g.apply(v2))))),
                 "associativity law");
  }
}
