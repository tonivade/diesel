/*
 * Copyright (c) 2018-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.laws;

import static com.github.tonivade.purefun.core.Function1.identity;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.github.tonivade.purefun.Kind;
import com.github.tonivade.purefun.core.Function1;
import com.github.tonivade.purefun.typeclasses.Applicative;

import java.util.function.Function;

public class ApplicativeLaws<F extends Kind<F, ?>> {

  private final Function<Kind<F, ?>, Object> eval;

  public ApplicativeLaws(Function<Kind<F, ?>, Object> eval) {
    this.eval = eval;
  }

  public void verifyLaws(Applicative<F> applicative) {
    assertAll(() -> identityLaw(applicative, applicative.pure("hola mundo!")),
              () -> homomorphismLaw(applicative, "hola mundo!", String::toUpperCase),
              () -> interchangeLaw(applicative, "hola mundo!", String::toUpperCase),
              () -> mapLaw(applicative, applicative.pure("hola mundo!"), String::toUpperCase));
  }

  private <A> void identityLaw(Applicative<F> applicative, Kind<F, A> value) {
    assertEquals(eval.apply(value), eval.apply(applicative.ap(value, applicative.pure(identity()))), "identity law");
  }

  private <A, B> void homomorphismLaw(Applicative<F> applicative, A value, Function1<A, B> f) {
    assertEquals(
        eval.apply(applicative.pure(f.apply(value))),
        eval.apply(applicative.ap(applicative.pure(value), applicative.pure(f))),
        "homomorphism law");
  }

  private <A, B> void interchangeLaw(Applicative<F> applicative, A value, Function1<A, B> f) {
    assertEquals(
        eval.apply(applicative.ap(applicative.pure(value), applicative.pure(f))),
        eval.apply(applicative.ap(applicative.pure(f), applicative.pure(_ -> f.apply(value)))),
        "interchange law");
  }

  private <A, B> void mapLaw(Applicative<F> applicative, Kind<F, A> value, Function1<A, B> f) {
    assertEquals(
        eval.apply(applicative.map(value, f)),
        eval.apply(applicative.ap(value, applicative.pure(f))), "map law");
  }
}
