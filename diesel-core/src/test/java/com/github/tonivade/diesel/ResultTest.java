/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

class ResultTest {

  @Test
  void attemptShouldCatchException() {
    var exception = new UnsupportedOperationException();

    var result = Result.attempt(() -> {
      throw exception;
    });

    assertThat(result).isEqualTo(Result.failure(exception));
  }

  @Test
  void attemptShouldThrowFatalException() {
    var exception = new StackOverflowError();

    assertThatThrownBy(() -> Result.attempt(() -> {
      throw exception;
    })).isSameAs(exception);
  }

  @Test
  void attemptShouldKeepInterruptedState() {
    var exception = new InterruptedException();

    var result = Result.attempt(() -> {
      throw exception;
    });

    assertThat(result).isEqualTo(Result.failure(exception));
    assertThat(Thread.currentThread().isInterrupted()).isTrue();
  }

  @Test
  void resultUnitContainsUnitValue() {
    assertThat(Result.<String>unit())
        .isEqualTo(Result.success(Unit.unit()));
  }

  @Test
  @SuppressWarnings("NullAway")
  void successRejectsNull() {
    assertThatThrownBy(() -> Result.<String, String>success(null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  @SuppressWarnings("NullAway")
  void failureRejectsNull() {
    assertThatThrownBy(() -> Result.<String, Integer>failure(null))
        .isInstanceOf(NullPointerException.class);
  }

}
